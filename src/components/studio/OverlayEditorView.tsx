import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
  Bell,
  Copy,
  Cpu,
  Crown,
  Download,
  Eye,
  EyeOff,
  Grid3X3,
  Hash,
  Heart,
  Layers,
  Lock,
  MessageSquare,
  Monitor,
  Palette,
  Play,
  Plus,
  RotateCcw,
  RotateCw,
  Settings2,
  Shield,
  ShieldCheck,
  Sliders,
  Smartphone,
  Sparkles,
  Star,
  ToggleLeft,
  ToggleRight,
  Trash2,
  Unlock,
  Upload,
  UserCheck,
  UserPlus,
} from 'lucide-react';
import {
  AlertAnimationType,
  AlertConfig,
  AlertType,
  AnimatedTextStyle,
  CreatorMediaSourceType,
  DEFAULT_ALERT_CONFIGS,
  ExitAnimationType,
  LoopAnimationType,
  OutputOrientation,
  OverlayAnchorPoint,
  OverlayLayer,
  OverlayTransition,
  StudioNavId,
} from '../../studio/studioEngine';
import {
  ANIMATED_TEXT_STYLES,
  CREATOR_MEDIA_SOURCES,
  DEFAULT_LOCAL_MEDIA_PERMISSIONS,
  EXIT_ANIMATIONS,
  LICENSED_ASSET_CATALOG,
  LOOP_ANIMATIONS,
  LocalMediaPermissionState,
  evaluateMediaMemoryPlan,
  evaluateSourceCompatibility,
  exportCreatorOverlaysSnapshot,
  parseCreatorOverlaysSnapshot,
  resolveLayerSourceType,
} from '../../studio/creatorStudio';
import {
  FloatingWidgetSize,
  OverlayScreenOrientationLock,
  OverlayScreenSettings,
  QUICK_OVERLAY_LAYOUT_PRESETS,
  QuickOverlayLayoutPresetId,
  StageBackdropMode,
  buildQuickOverlayLayoutPreset,
  computeAnchorPosition,
  duplicateOverlayLayer,
  loadOverlayScreenSettings,
  saveOverlayScreenSettings,
} from '../../studio/overlayScreenSettings';
import { OverlayCanvasRenderer } from './OverlayCanvasRenderer';
import {
  PremiumButton,
  PremiumCard,
  PremiumInput,
  PremiumSlider,
  PremiumToggle,
  PremiumEmptyState,
  PremiumBadge,
} from '../prisma-live/ui/PremiumComponents';

interface OverlayEditorViewProps {
  overlays: OverlayLayer[];
  activeStream: MediaStream | null;
  onAddOverlay: (layer: OverlayLayer) => void;
  onUpdateOverlay: (id: string, patch: Partial<OverlayLayer>) => void;
  onRemoveOverlay: (id: string) => void;
  onMoveLayer: (id: string, direction: 'UP' | 'DOWN') => void;
  onReplaceOverlays?: (nextOverlays: OverlayLayer[]) => void;
  onNavigate: (nav: StudioNavId) => void;
}

const TRANSITION_OPTIONS: ReadonlyArray<{ value: OverlayTransition; label: string }> = [
  { value: 'NONE', label: 'None (Cut)' },
  { value: 'FADE', label: 'Fade In' },
  { value: 'SLIDE_LEFT', label: 'Slide Left' },
  { value: 'SLIDE_UP', label: 'Slide Up' },
  { value: 'SCALE_POP', label: 'Scale Pop' },
];

type StudioDeckTab = 'my-overlays' | 'layer-edit' | 'add-source' | 'widgets' | 'chat-settings' | 'screen-settings' | 'alerts';
type SourceCategoryFilter = 'ALL' | 'TEXT' | 'IMAGE' | 'VIDEO' | 'LIVE_FEED' | 'AUDIO';

const ANCHOR_GRID: ReadonlyArray<{ id: OverlayAnchorPoint; label: string }> = [
  { id: 'TOP_LEFT', label: 'TL' },
  { id: 'TOP_CENTER', label: 'TC' },
  { id: 'TOP_RIGHT', label: 'TR' },
  { id: 'MID_LEFT', label: 'ML' },
  { id: 'CENTER', label: 'Center' },
  { id: 'MID_RIGHT', label: 'MR' },
  { id: 'BOTTOM_LEFT', label: 'BL' },
  { id: 'BOTTOM_CENTER', label: 'BC' },
  { id: 'BOTTOM_RIGHT', label: 'BR' },
];

function memoryBarWidthClass(percent: number): string {
  if (percent >= 90) return 'w-full';
  if (percent >= 75) return 'w-5/6';
  if (percent >= 60) return 'w-2/3';
  if (percent >= 45) return 'w-1/2';
  if (percent >= 30) return 'w-1/3';
  if (percent >= 15) return 'w-1/5';
  if (percent > 0) return 'w-1/12';
  return 'w-0';
}

export const OverlayEditorView: React.FC<OverlayEditorViewProps> = ({
  overlays,
  activeStream,
  onAddOverlay,
  onUpdateOverlay,
  onRemoveOverlay,
  onMoveLayer,
  onReplaceOverlays,
  onNavigate,
}) => {
  const [selectedId, setSelectedId] = useState<string | null>(overlays[0]?.id ?? null);
  const [previewOrientation, setPreviewOrientation] = useState<OutputOrientation>('LANDSCAPE_16_9');
  const [animationEpoch, setAnimationEpoch] = useState<number>(0);
  const [deckTab, setDeckTab] = useState<StudioDeckTab>('my-overlays');
  const [sourceFilter, setSourceFilter] = useState<SourceCategoryFilter>('ALL');

  // Persisted Mobile Overlay Screen Settings
  const [screenSettings, setScreenSettings] = useState<OverlayScreenSettings>(() =>
    loadOverlayScreenSettings(),
  );
  const [showAdvancedCompat, setShowAdvancedCompat] = useState<boolean>(false);

  // Alert System State
  const [alertConfigs, setAlertConfigs] = useState<AlertConfig[]>([...DEFAULT_ALERT_CONFIGS]);
  const [maxQueue, setMaxQueue] = useState<number>(5);
  const [testMode, setTestMode] = useState<boolean>(false);
  const [showCustomForm, setShowCustomForm] = useState<boolean>(false);
  const [editingAlertId, setEditingAlertId] = useState<string | null>(null);

  const handleUpdateAlertConfig = (id: string, patch: Partial<AlertConfig>) => {
    setAlertConfigs((prev) =>
      prev.map((a) => (a.id === id ? { ...a, ...patch } : a))
    );
    setStatusNotice(`Updated ${patch.type ?? 'alert'} configuration`);
  };

  const handleTestAlert = (alert: AlertConfig) => {
    const preview = alert.template
      .replace('{{name}', 'TestUser')
      .replace('{{amount}', '100')
      .replace('{{tier}', 'Tier 1')
      .replace('{{message}', 'Thanks!');
    setStatusNotice(`Test alert fired: ${alert.type} - "${preview}"`);
    setAnimationEpoch((n) => n + 1);
  };

  const handleAddCustomAlert = () => {
    setShowCustomForm(true);
    setEditingAlertId(null);
  };

  // Add Source Form State
  const [sourceType, setSourceType] = useState<CreatorMediaSourceType>('TEXT');
  const [textStyle, setTextStyle] = useState<AnimatedTextStyle>('LOWER_THIRD');
  const [newTitle, setNewTitle] = useState('');
  const [newContent, setNewContent] = useState('');
  const [newSubtext, setNewSubtext] = useState('');
  const [newUriOrQr, setNewUriOrQr] = useState('');
  const [uploadError, setUploadError] = useState<string | null>(null);

  // Save & Restore JSON Snapshot state
  const [savedSnapshotJson, setSavedSnapshotJson] = useState<string | null>(() => {
    try {
      return typeof window !== 'undefined'
        ? window.localStorage.getItem('tgk_studio_saved_overlay_layout_v1')
        : null;
    } catch {
      return null;
    }
  });
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  // Android 13+/14+ Local Media Permissions simulator
  const [permissions, setPermissions] = useState<LocalMediaPermissionState>(
    DEFAULT_LOCAL_MEDIA_PERMISSIONS,
  );

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);

  const updateScreenSettings = (patch: Partial<OverlayScreenSettings>) => {
    setScreenSettings((prev) => {
      const next = { ...prev, ...patch };
      saveOverlayScreenSettings(next);
      return next;
    });
  };

  useEffect(() => {
    if (screenSettings.orientationLock === 'LOCK_LANDSCAPE') {
      setPreviewOrientation('LANDSCAPE_16_9');
    } else if (screenSettings.orientationLock === 'LOCK_PORTRAIT') {
      setPreviewOrientation('PORTRAIT_9_16');
    }
  }, [screenSettings.orientationLock]);

  useEffect(() => {
    const el = videoRef.current;
    if (!el) return;
    el.srcObject = activeStream;
    if (activeStream) {
      el.play().catch(() => {});
    }
  }, [activeStream, previewOrientation]);

  const stackTopFirst = useMemo(
    () => [...overlays].sort((a, b) => b.zIndex - a.zIndex),
    [overlays],
  );
  const selectedLayer =
    overlays.find((l) => l.id === selectedId) ?? stackTopFirst[0] ?? null;

  const visibleCount = useMemo(() => overlays.filter((l) => l.visible).length, [overlays]);
  const memoryPlan = useMemo(() => evaluateMediaMemoryPlan(overlays, 64), [overlays]);
  const compatibilityReports = useMemo(
    () => overlays.map((layer) => evaluateSourceCompatibility(layer, permissions)),
    [overlays, permissions],
  );
  const compatibilityById = useMemo(
    () => new Map(compatibilityReports.map((r) => [r.layerId, r])),
    [compatibilityReports],
  );

  const filteredSources = useMemo(
    () =>
      sourceFilter === 'ALL'
        ? CREATOR_MEDIA_SOURCES
        : CREATOR_MEDIA_SOURCES.filter((s) => s.category === sourceFilter),
    [sourceFilter],
  );

  const safeUpdate = (id: string, patch: Partial<OverlayLayer>) => {
    const layer = overlays.find((l) => l.id === id);
    const isUnlockOnly =
      Object.keys(patch).length === 1 && Object.prototype.hasOwnProperty.call(patch, 'locked');
    if (layer?.locked && !isUnlockOnly) {
      setStatusNotice(`"${layer.title}" is locked. Unlock it before editing.`);
      return;
    }
    setStatusNotice(null);
    onUpdateOverlay(id, patch);
  };

  const safeRemove = (id: string) => {
    const layer = overlays.find((l) => l.id === id);
    if (layer?.locked) {
      setStatusNotice(`"${layer.title}" is locked. Unlock it before removing.`);
      return;
    }
    setStatusNotice(null);
    onRemoveOverlay(id);
  };

  const safeMove = (id: string, dir: 'UP' | 'DOWN') => {
    const layer = overlays.find((l) => l.id === id);
    if (layer?.locked) {
      setStatusNotice(`"${layer.title}" is locked. Unlock it before reordering.`);
      return;
    }
    setStatusNotice(null);
    onMoveLayer(id, dir);
  };

  const handleDuplicateLayer = (id: string) => {
    const copy = duplicateOverlayLayer(overlays, id, `ov-copy-${Date.now()}`);
    if (!copy) return;
    onAddOverlay(copy);
    setSelectedId(copy.id);
    setStatusNotice(`Duplicated "${copy.title}".`);
  };

  const handleApplyQuickLayout = (presetId: QuickOverlayLayoutPresetId) => {
    if (!onReplaceOverlays) return;
    const preset = buildQuickOverlayLayoutPreset(presetId);
    onReplaceOverlays(preset.layers);
    setPreviewOrientation(preset.orientation);
    setSelectedId(preset.layers[0]?.id ?? null);
    setAnimationEpoch((n) => n + 1);
    setStatusNotice(`Applied "${preset.label}" overlay screen layout (${preset.layers.length} layers).`);
  };

  const handleSaveSnapshot = () => {
    const json = exportCreatorOverlaysSnapshot(overlays);
    setSavedSnapshotJson(json);
    try {
      window.localStorage.setItem('tgk_studio_saved_overlay_layout_v1', json);
    } catch {
      /* ignore storage quota limits */
    }
    setStatusNotice(`Saved overlay layout (${overlays.length} layers).`);
  };

  const handleRestoreSnapshot = () => {
    if (!savedSnapshotJson || !onReplaceOverlays) return;
    const parsed = parseCreatorOverlaysSnapshot(savedSnapshotJson);
    if (!parsed.valid) {
      setStatusNotice(parsed.error);
      return;
    }
    onReplaceOverlays(parsed.overlays);
    setSelectedId(parsed.overlays[0]?.id ?? null);
    setStatusNotice(`Restored ${parsed.overlays.length} overlay layers from saved layout.`);
  };

  const handleAddCreatorSource = (e: React.FormEvent) => {
    e.preventDefault();
    const nextZ = overlays.reduce((max, l) => Math.max(max, l.zIndex), -1) + 1;
    const presetText = ANIMATED_TEXT_STYLES.find((t) => t.style === textStyle);
    const descriptor = CREATOR_MEDIA_SOURCES.find((d) => d.type === sourceType);

    const headline =
      newContent.trim() ||
      (sourceType === 'TEXT' || sourceType === 'LOGO'
        ? presetText?.defaultHeadline ?? 'TGK LIVE'
        : descriptor?.label ?? sourceType);
    const title = newTitle.trim() || `${descriptor?.shortLabel ?? sourceType} Layer`;

    const isTicker = sourceType === 'TEXT' && textStyle === 'SCROLLING_TICKER';
    const isLogo = sourceType === 'LOGO' || textStyle === 'CHANNEL_BRANDING';
    const isQr = sourceType === 'QR_CODE';

    const mediaType: OverlayLayer['mediaType'] =
      sourceType === 'GIF'
        ? 'ANIMATED_GIF'
        : sourceType === 'PNG' || sourceType === 'JPEG' || sourceType === 'QR_CODE'
          ? 'IMAGE_PNG'
          : isLogo
            ? 'LOGO'
            : 'TEXT';

    const defaultAssetUrl =
      sourceType === 'WEB_WIDGET'
        ? newUriOrQr.trim() || 'https://tgkstudio.app/widgets/live-alerts'
        : sourceType === 'EXTERNAL_RTMP'
          ? newUriOrQr.trim() || 'rtmps://ingest.tgkstudio.app/live/guest-cam'
          : sourceType === 'LOCAL_VIDEO' || sourceType === 'VIDEO_PLAYLIST'
            ? newUriOrQr.trim() || 'content://media/external/video/media/402'
            : sourceType === 'AUDIO_ASSET'
              ? newUriOrQr.trim() || 'bundled://tgk-cc0-audio/stinger.wav'
              : newUriOrQr.trim() || null;

    const created: OverlayLayer = {
      id: `ov-${sourceType.toLowerCase()}-${Date.now()}`,
      title,
      kind: isTicker ? 'TICKER' : isLogo ? 'WATERMARK' : sourceType === 'TEXT' ? 'LOWER_THIRD' : 'GRAPHIC',
      mediaType,
      creatorSourceType: sourceType,
      animatedTextStyle: sourceType === 'TEXT' || sourceType === 'LOGO' ? textStyle : undefined,
      content: headline,
      subtext:
        newSubtext.trim() ||
        (isQr ? '@tgkstudio' : presetText?.defaultSubtext ?? ''),
      assetUrl: isQr ? null : defaultAssetUrl,
      assetFileName: null,
      qrPayload: isQr ? newUriOrQr.trim() || 'https://tgkstudio.app/@tgkstudio' : undefined,
      playlistItems:
        sourceType === 'VIDEO_PLAYLIST'
          ? ['content://media/external/video/intro.mp4', 'content://media/external/video/highlights.mp4']
          : sourceType === 'IMAGE_PLAYLIST'
            ? ['content://media/external/images/sponsor1.png', 'content://media/external/images/sponsor2.jpg']
            : undefined,
      visible: true,
      xPercent: isTicker ? 0 : isQr ? 78 : isLogo ? 4 : 6,
      yPercent: isTicker ? 90 : isQr ? 8 : isLogo ? 6 : 64,
      widthPercent: isTicker ? 100 : isQr ? 16 : 36,
      heightPercent: isTicker ? 10 : isQr ? 24 : 16,
      opacity: 0.96,
      scale: 1.0,
      rotationDeg: 0,
      transition: isQr ? 'SCALE_POP' : isTicker ? 'SLIDE_UP' : 'SLIDE_LEFT',
      exitTransition: 'FADE_OUT',
      loopAnimation: isTicker ? 'SCROLL_MARQUEE' : 'NONE',
      zIndex: nextZ,
      locked: false,
      licenseId:
        sourceType === 'AUDIO_ASSET'
          ? 'CC0-1.0'
          : sourceType === 'TEXT' || sourceType === 'LOGO' || sourceType === 'QR_CODE'
            ? 'TGK-Original-Vector-1.0'
            : 'USER-OWNED',
      licenseAttribution:
        sourceType === 'AUDIO_ASSET'
          ? 'Public Domain Studio Synth Stingers'
          : 'TGK LIVE Creator Asset',
      commercialPermitted: true,
      estimatedWidthPx: sourceType === 'GIF' ? 960 : sourceType === 'LOCAL_VIDEO' ? 1920 : 512,
      estimatedHeightPx: sourceType === 'GIF' ? 960 : sourceType === 'LOCAL_VIDEO' ? 1080 : 512,
      gifFrameCount: sourceType === 'GIF' ? 72 : 1,
      gifFps: sourceType === 'GIF' ? 24 : 15,
    };

    onAddOverlay(created);
    setSelectedId(created.id);
    setDeckTab('layer-edit');
    setStatusNotice(`Added ${descriptor?.label ?? sourceType}: "${created.title}".`);
    setNewTitle('');
    setNewContent('');
    setNewSubtext('');
    setNewUriOrQr('');
  };

  const handleAddWidget = (widgetId: string) => {
    const nextZ = overlays.reduce((max, l) => Math.max(max, l.zIndex), -1) + 1;

    const widgetPresets: Record<
      string,
      Partial<OverlayLayer> & { title: string; kind: OverlayLayer['kind'] }
    > = {
      chat_box: {
        title: 'Live Chat Box',
        kind: 'LOWER_THIRD',
        creatorSourceType: 'WEB_WIDGET',
        mediaType: 'TEXT',
        animatedTextStyle: 'LOWER_THIRD',
        content: 'Live Chat',
        subtext: 'Multi-platform • Custom font/color/animation',
        assetUrl: 'https://tgkstudio.app/widgets/chat',
        xPercent: 6,
        yPercent: 68,
        widthPercent: 38,
        heightPercent: 28,
        transition: 'SLIDE_UP',
        loopAnimation: 'NONE',
      },
      alert_box: {
        title: 'Alert Box',
        kind: 'GRAPHIC',
        creatorSourceType: 'WEB_WIDGET',
        mediaType: 'TEXT',
        animatedTextStyle: 'ALERT_POP',
        content: 'New Follower!',
        subtext: 'Follower/Sub/Donation • Custom images/sounds',
        assetUrl: 'https://tgkstudio.app/widgets/alerts',
        xPercent: 56,
        yPercent: 12,
        widthPercent: 38,
        heightPercent: 22,
        transition: 'SCALE_POP',
        loopAnimation: 'NONE',
      },
      event_list: {
        title: 'Event List',
        kind: 'TICKER',
        creatorSourceType: 'TEXT',
        mediaType: 'TEXT',
        animatedTextStyle: 'SCROLLING_TICKER',
        content: 'Recent Events',
        subtext: 'Follows • Subs • Donations • Auto-scroll',
        assetUrl: null,
        xPercent: 0,
        yPercent: 88,
        widthPercent: 100,
        heightPercent: 10,
        transition: 'SLIDE_LEFT',
        loopAnimation: 'SCROLL_MARQUEE',
      },
      goal_bar: {
        title: 'Goal Bar',
        kind: 'GRAPHIC',
        creatorSourceType: 'TEXT',
        mediaType: 'TEXT',
        animatedTextStyle: 'PROGRESS_BAR',
        content: '$0 / $500',
        subtext: 'Progress bar with target amount',
        assetUrl: null,
        xPercent: 6,
        yPercent: 12,
        widthPercent: 88,
        heightPercent: 8,
        transition: 'SLIDE_LEFT',
        loopAnimation: 'NONE',
      },
      label: {
        title: 'Animated Label',
        kind: 'LOWER_THIRD',
        creatorSourceType: 'TEXT',
        mediaType: 'TEXT',
        animatedTextStyle: 'LOWER_THIRD',
        content: 'TGK LIVE',
        subtext: 'Custom text with entrance/exit/loop animation',
        assetUrl: null,
        xPercent: 6,
        yPercent: 6,
        widthPercent: 34,
        heightPercent: 16,
        transition: 'FADE',
        loopAnimation: 'NONE',
      },
      browser_source: {
        title: 'Browser Source',
        kind: 'GRAPHIC',
        creatorSourceType: 'WEB_WIDGET',
        mediaType: 'TEXT',
        animatedTextStyle: undefined,
        content: 'StreamElements / Streamlabs',
        subtext: 'Paste any widget URL (alerts, chat, goals, etc.)',
        assetUrl: 'https://tgkstudio.app/widgets/browser',
        xPercent: 30,
        yPercent: 30,
        widthPercent: 40,
        heightPercent: 40,
        transition: 'SCALE_POP',
        loopAnimation: 'NONE',
      },
    };

    const preset = widgetPresets[widgetId];
    if (!preset) return;

    const created: OverlayLayer = {
      id: `ov-widget-${widgetId}-${Date.now()}`,
      title: preset.title,
      kind: preset.kind,
      mediaType: preset.mediaType!,
      creatorSourceType: preset.creatorSourceType!,
      animatedTextStyle: preset.animatedTextStyle,
      content: preset.content!,
      subtext: preset.subtext!,
      assetUrl: preset.assetUrl ?? null,
      assetFileName: null,
      visible: true,
      xPercent: preset.xPercent!,
      yPercent: preset.yPercent!,
      widthPercent: preset.widthPercent!,
      heightPercent: preset.heightPercent!,
      opacity: 0.96,
      scale: 1.0,
      rotationDeg: 0,
      transition: preset.transition!,
      exitTransition: 'FADE_OUT',
      loopAnimation: preset.loopAnimation!,
      zIndex: nextZ,
      locked: false,
      licenseId: 'TGK-Widget-1.0',
      licenseAttribution: 'TGK LIVE Widget Store',
      commercialPermitted: true,
      estimatedWidthPx: 512,
      estimatedHeightPx: 512,
      gifFrameCount: 1,
      gifFps: 15,
    };

    onAddOverlay(created);
    setSelectedId(created.id);
    setDeckTab('layer-edit');
    setStatusNotice(`Added Widget: "${created.title}".`);
  };

  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    setUploadError(null);
    const file = e.target.files?.[0];
    if (!file) return;
    const lower = file.name.toLowerCase();
    const isPng = file.type === 'image/png' || lower.endsWith('.png');
    const isJpeg = file.type === 'image/jpeg' || lower.endsWith('.jpg') || lower.endsWith('.jpeg');
    const isGif = file.type === 'image/gif' || lower.endsWith('.gif');
    const isVideo = file.type.startsWith('video/') || lower.endsWith('.mp4') || lower.endsWith('.webm');
    const isAudio = file.type.startsWith('audio/') || lower.endsWith('.wav') || lower.endsWith('.mp3');

    if (!isPng && !isJpeg && !isGif && !isVideo && !isAudio) {
      setUploadError('Supported local uploads: PNG, JPEG, GIF, MP4/WebM video, and WAV/MP3 audio.');
      e.target.value = '';
      return;
    }

    const objectUrl = URL.createObjectURL(file);
    const nextZ = overlays.reduce((max, l) => Math.max(max, l.zIndex), -1) + 1;
    const detectedType: CreatorMediaSourceType = isGif
      ? 'GIF'
      : isJpeg
        ? 'JPEG'
        : isVideo
          ? 'LOCAL_VIDEO'
          : isAudio
            ? 'AUDIO_ASSET'
            : 'PNG';

    const created: OverlayLayer = {
      id: `ov-file-${Date.now()}`,
      title: file.name.replace(/\.[^.]+$/, ''),
      kind: 'GRAPHIC',
      mediaType: isGif ? 'ANIMATED_GIF' : isAudio ? 'TEXT' : 'IMAGE_PNG',
      creatorSourceType: detectedType,
      content: file.name,
      subtext: `${detectedType} · Local Media`,
      assetUrl: objectUrl,
      assetFileName: file.name,
      visible: true,
      xPercent: 60,
      yPercent: 12,
      widthPercent: 28,
      heightPercent: 24,
      opacity: 1.0,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'SCALE_POP',
      exitTransition: 'FADE_OUT',
      loopAnimation: 'NONE',
      zIndex: nextZ,
      locked: false,
      licenseId: 'USER-OWNED',
      licenseAttribution: 'Creator Local Device Media',
      commercialPermitted: true,
      estimatedWidthPx: isVideo ? 1920 : isGif ? 800 : 1024,
      estimatedHeightPx: isVideo ? 1080 : isGif ? 800 : 1024,
      gifFrameCount: isGif ? 64 : 1,
      gifFps: isGif ? 24 : 15,
    };
    onAddOverlay(created);
    setSelectedId(created.id);
    setDeckTab('layer-edit');
    setStatusNotice(`Imported local ${detectedType}: ${file.name}`);
    e.target.value = '';
  };

  const stageBgClass =
    screenSettings.stageBackdrop === 'CHROMA_GREEN'
      ? 'bg-[#00B140]'
      : screenSettings.stageBackdrop === 'GAMEPLAY_GRID'
        ? 'bg-[radial-gradient(circle_at_25%_20%,rgba(124,58,237,0.28),transparent_48%),radial-gradient(circle_at_80%_75%,rgba(34,211,238,0.22),transparent_45%),linear-gradient(180deg,#0E1120_0%,#080910_100%)]'
        : 'bg-[#090B12]';

  return (
    <div data-testid="overlay-studio-view" className="space-y-4">
      {/* Compact Header Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-extrabold tracking-tight text-white">
            Overlay Studio &amp; Screen Settings
          </h1>
          <p className="text-xs text-[#94A3B8]">
            Tap or drag overlays directly on screen, resize corners, toggle floating HUD &amp; Privacy Shield.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleSaveSnapshot}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-[#262A40] bg-[#131624] px-3 py-1.5 text-xs font-semibold text-[#CBD5E1] hover:border-[#22D3EE]/60 hover:text-white cursor-pointer"
          >
            <Download className="h-3.5 w-3.5 text-[#22D3EE]" />
            <span>Save</span>
          </button>
          <button
            type="button"
            disabled={!savedSnapshotJson || !onReplaceOverlays}
            onClick={handleRestoreSnapshot}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-[#262A40] bg-[#131624] px-3 py-1.5 text-xs font-semibold text-[#CBD5E1] hover:border-[#22D3EE]/60 hover:text-white disabled:opacity-40 cursor-pointer"
          >
            <RotateCcw className="h-3.5 w-3.5 text-[#22D3EE]" />
            <span>Restore</span>
          </button>
          <button
            type="button"
            onClick={() => setAnimationEpoch((n) => n + 1)}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-[#262A40] bg-[#131624] px-3 py-1.5 text-xs font-semibold text-[#CBD5E1] hover:border-[#A855F7]/60 hover:text-white cursor-pointer"
          >
            <Play className="h-3.5 w-3.5 text-[#C084FC]" />
            <span>Replay FX</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('live-studio')}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl bg-gradient-to-r from-[#EF4444] to-[#E11D48] px-4 py-1.5 text-xs font-bold text-white hover:opacity-95 cursor-pointer"
          >
            <span>Go Live</span>
          </button>
        </div>
      </div>

      {statusNotice && (
        <div
          data-testid="overlay-status-notice"
          className="rounded-xl border border-[#22D3EE]/35 bg-[#0D1E2A] px-3.5 py-2 text-xs text-[#E0F2FE]"
        >
          {statusNotice}
        </div>
      )}

      <div className="grid grid-cols-1 gap-5 xl:grid-cols-12">
        {/* LEFT (7 cols): Full-Bleed Mobile-Studio Broadcast Stage + Quick Bar */}
        <div className="xl:col-span-7 space-y-3">
          <section className="overflow-hidden rounded-2xl border border-[#23263A] bg-[#0D0F1A]">
            {/* Stage Quick HUD Bar */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#1E2235] bg-[#121524] px-3.5 py-2.5 text-xs">
              <div className="flex flex-wrap items-center gap-1.5">
                <div className="flex items-center gap-0.5 rounded-xl border border-[#262A40] bg-[#0A0C14] p-0.5">
                  {(['LANDSCAPE_16_9', 'PORTRAIT_9_16'] as const).map((o) => (
                    <button
                      key={o}
                      type="button"
                      data-testid={`stage-orient-${o === 'LANDSCAPE_16_9' ? '16x9' : '9x16'}`}
                      onClick={() => {
                        setPreviewOrientation(o);
                        if (screenSettings.orientationLock !== 'AUTO') {
                          updateScreenSettings({ orientationLock: 'AUTO' });
                        }
                      }}
                      className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-bold cursor-pointer ${
                        previewOrientation === o
                          ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                          : 'text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {o === 'LANDSCAPE_16_9' ? (
                        <Monitor className="h-3 w-3" />
                      ) : (
                        <Smartphone className="h-3 w-3" />
                      )}
                      <span>{o === 'LANDSCAPE_16_9' ? '16:9' : '9:16'}</span>
                    </button>
                  ))}
                </div>

                <div className="flex items-center gap-0.5 rounded-xl border border-[#262A40] bg-[#0A0C14] p-0.5">
                  {(
                    [
                      ['GAMEPLAY_GRID', 'Game'],
                      ['DARK_STUDIO', 'Dark'],
                      ['CHROMA_GREEN', 'Chroma'],
                    ] as ReadonlyArray<[StageBackdropMode, string]>
                  ).map(([mode, label]) => (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => updateScreenSettings({ stageBackdrop: mode })}
                      className={`rounded-lg px-2 py-1 text-[11px] font-semibold cursor-pointer ${
                        screenSettings.stageBackdrop === mode
                          ? 'bg-[#1E2238] text-[#22D3EE]'
                          : 'text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  data-testid="overlay-toggle-guides-btn"
                  onClick={() =>
                    updateScreenSettings({ showSafeGuides: !screenSettings.showSafeGuides })
                  }
                  className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                    screenSettings.showSafeGuides
                      ? 'border-[#22D3EE]/50 bg-[#22D3EE]/15 text-[#22D3EE]'
                      : 'border-[#262A40] bg-[#0A0C14] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  <Grid3X3 className="h-3 w-3" />
                  <span>Guides</span>
                </button>
                <button
                  type="button"
                  data-testid="overlay-toggle-snap-btn"
                  onClick={() => updateScreenSettings({ snapToGrid: !screenSettings.snapToGrid })}
                  className={`rounded-lg border px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                    screenSettings.snapToGrid
                      ? 'border-[#8B5CF6]/55 bg-[#8B5CF6]/20 text-[#E9D5FF]'
                      : 'border-[#262A40] bg-[#0A0C14] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  Snap {screenSettings.snapToGrid ? `${screenSettings.gridStepPercent}%` : 'Off'}
                </button>
                <button
                  type="button"
                  data-testid="overlay-toggle-hud-btn"
                  onClick={() =>
                    updateScreenSettings({ floatingHudEnabled: !screenSettings.floatingHudEnabled })
                  }
                  className={`rounded-lg border px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                    screenSettings.floatingHudEnabled
                      ? 'border-[#EC4899]/55 bg-[#EC4899]/18 text-[#F9A8D4]'
                      : 'border-[#262A40] bg-[#0A0C14] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  HUD
                </button>
                <button
                  type="button"
                  data-testid="overlay-toggle-privacy-btn"
                  onClick={() =>
                    updateScreenSettings({
                      privacyShieldActive: !screenSettings.privacyShieldActive,
                    })
                  }
                  className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                    screenSettings.privacyShieldActive
                      ? 'border-[#EF4444]/60 bg-[#EF4444]/20 text-[#FCA5A5]'
                      : 'border-[#262A40] bg-[#0A0C14] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  <EyeOff className="h-3 w-3" />
                  <span>Privacy</span>
                </button>
              </div>
            </div>

            {/* Interactive Compositor Stage */}
            <div className="flex items-center justify-center bg-[#06070D] p-3 sm:p-4">
              <div
                data-testid="overlay-editor-stage"
                className={`relative overflow-hidden rounded-xl border border-[#262B42] ${stageBgClass} ${
                  previewOrientation === 'PORTRAIT_9_16'
                    ? 'aspect-[9/16] h-[420px] max-w-full'
                    : 'aspect-video w-full'
                }`}
              >
                {activeStream && (
                  <video
                    ref={videoRef}
                    muted
                    playsInline
                    autoPlay
                    className="h-full w-full object-cover opacity-85"
                  />
                )}

                {!activeStream && screenSettings.stageBackdrop === 'GAMEPLAY_GRID' && (
                  <div
                    aria-hidden="true"
                    className="pointer-events-none absolute inset-0 flex items-center justify-center"
                  >
                    <div className="text-center opacity-50">
                      <div className="font-mono text-[10px] tracking-[0.22em] text-[#94A3B8]">
                        TGK LIVE COMPOSITOR · {previewOrientation === 'PORTRAIT_9_16' ? '9:16' : '16:9'}
                      </div>
                      <div className="mt-1 text-xs text-[#64748B]">
                        Drag any overlay or pull the pink corner dot to resize
                      </div>
                    </div>
                  </div>
                )}

                {screenSettings.showLiveWatermark && (
                  <div
                    aria-hidden="true"
                    className="pointer-events-none absolute right-2.5 bottom-2 z-20 font-mono text-[9px] font-bold tracking-widest text-white/45"
                  >
                    TGK LIVE
                  </div>
                )}

                <OverlayCanvasRenderer
                  overlays={overlays}
                  selectedLayerId={selectedLayer?.id ?? null}
                  onSelectLayer={(id) => {
                    setSelectedId(id);
                  }}
                  onDragMoveLayer={(id, xPercent, yPercent) =>
                    safeUpdate(id, { xPercent, yPercent })
                  }
                  onResizeLayer={(id, widthPercent, heightPercent) =>
                    safeUpdate(id, { widthPercent, heightPercent })
                  }
                  onRotateLayer={(id, rotationDeg) =>
                    safeUpdate(id, { rotationDeg })
                  }
                  showSafeGuides={screenSettings.showSafeGuides}
                  safeMarginPercent={screenSettings.safeMarginPercent}
                  snapToGrid={screenSettings.snapToGrid}
                  gridStepPercent={screenSettings.gridStepPercent}
                  touchLockActive={screenSettings.touchLockDuringLive}
                  floatingHud={{
                    enabled: screenSettings.floatingHudEnabled,
                    size: screenSettings.floatingHudSize,
                    opacity: screenSettings.floatingHudOpacity,
                    showChat: screenSettings.floatingHudShowChat,
                    autoDim: screenSettings.floatingHudAutoDim,
                  }}
                  privacyShield={{
                    active: screenSettings.privacyShieldActive,
                    message: screenSettings.privacyShieldMessage,
                  }}
                  animationEpoch={animationEpoch}
                  compact={previewOrientation === 'PORTRAIT_9_16'}
                  previewOrientation={previewOrientation}
                />
              </div>
            </div>

            {/* Selected Layer Quick Action Strip */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#1E2235] bg-[#121524] px-3.5 py-2.5 text-xs">
              {selectedLayer ? (
                <>
                  <div className="min-w-0 flex items-center gap-2">
                    <span className="truncate font-bold text-white">{selectedLayer.title}</span>
                    <span className="font-mono text-[10px] text-[#22D3EE] tabular-nums">
                      ({selectedLayer.xPercent}%, {selectedLayer.yPercent}%) ·{' '}
                      {selectedLayer.widthPercent ?? 34}×{selectedLayer.heightPercent ?? 16}%
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center gap-1">
                    <button
                      type="button"
                      disabled={Boolean(selectedLayer.locked)}
                      onClick={() =>
                        safeUpdate(
                          selectedLayer.id,
                          computeAnchorPosition(
                            'CENTER',
                            selectedLayer.widthPercent ?? 34,
                            selectedLayer.heightPercent ?? 16,
                            screenSettings.safeMarginPercent,
                          ),
                        )
                      }
                      className="rounded-lg border border-[#262A40] bg-[#181B2E] px-2.5 py-1 text-[11px] font-semibold text-[#CBD5E1] hover:border-[#22D3EE]/50 hover:text-white disabled:opacity-40 cursor-pointer"
                    >
                      Center
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        safeUpdate(selectedLayer.id, { locked: !selectedLayer.locked })
                      }
                      aria-label={selectedLayer.locked ? 'Unlock selected layer' : 'Lock selected layer'}
                      className={`rounded-lg border p-1.5 cursor-pointer ${
                        selectedLayer.locked
                          ? 'border-[#8B5CF6] bg-[#8B5CF6]/20 text-[#E9D5FF]'
                          : 'border-[#262A40] bg-[#181B2E] text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {selectedLayer.locked ? (
                        <Lock className="h-3.5 w-3.5" />
                      ) : (
                        <Unlock className="h-3.5 w-3.5" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDuplicateLayer(selectedLayer.id)}
                      aria-label={`Duplicate ${selectedLayer.title}`}
                      className="rounded-lg border border-[#262A40] bg-[#181B2E] p-1.5 text-[#CBD5E1] hover:border-[#22D3EE]/50 hover:text-white cursor-pointer"
                    >
                      <Copy className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      disabled={Boolean(selectedLayer.locked)}
                      onClick={() => safeUpdate(selectedLayer.id, { visible: !selectedLayer.visible })}
                      aria-label={`Toggle ${selectedLayer.title} visibility`}
                      className="rounded-lg border border-[#262A40] bg-[#181B2E] p-1.5 text-[#22D3EE] disabled:opacity-40 cursor-pointer"
                    >
                      {selectedLayer.visible ? (
                        <Eye className="h-3.5 w-3.5" />
                      ) : (
                        <EyeOff className="h-3.5 w-3.5 text-[#64748B]" />
                      )}
                    </button>
                    <button
                      type="button"
                      disabled={Boolean(selectedLayer.locked)}
                      onClick={() => safeRemove(selectedLayer.id)}
                      aria-label={`Delete ${selectedLayer.title}`}
                      className="rounded-lg border border-[#262A40] bg-[#181B2E] p-1.5 text-[#94A3B8] hover:text-[#FCA5A5] disabled:opacity-40 cursor-pointer"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </>
              ) : (
                <div className="text-[#94A3B8]">
                  No overlay selected. Tap &ldquo;Add Source&rdquo; to place text, logos, widgets, or media.
                </div>
              )}
            </div>
          </section>

          {/* 1-Tap Mobile Studio Layout Presets */}
          <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-3.5 space-y-2.5">
            <div className="flex items-center justify-between text-xs">
              <div className="flex items-center gap-1.5 font-bold text-white">
                <Sparkles className="h-3.5 w-3.5 text-[#C084FC]" />
                <span>Quick Overlay Screen Layouts</span>
              </div>
              <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                {visibleCount}/{overlays.length} visible
              </span>
            </div>
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
              {QUICK_OVERLAY_LAYOUT_PRESETS.map((preset) => (
                <button
                  key={preset.id}
                  type="button"
                  data-testid={`quick-layout-${preset.id.toLowerCase()}`}
                  onClick={() => handleApplyQuickLayout(preset.id)}
                  className="rounded-xl border border-[#24283D] bg-[#0B0D16] px-3 py-2.5 text-left transition-colors hover:border-[#8B5CF6]/70 hover:bg-[#161329] cursor-pointer"
                >
                  <div className="text-xs font-bold text-white truncate">{preset.label}</div>
                  <div className="mt-0.5 text-[10px] text-[#94A3B8] truncate">{preset.subtitle}</div>
                </button>
              ))}
            </div>
          </section>
        </div>

        {/* RIGHT (5 cols): Mobile-Studio 4-Tab Overlay Deck */}
        <div className="xl:col-span-5 space-y-3">
          {/* 4-Tab Studio Deck Switcher */}
          <div
            role="tablist"
            aria-label="Overlay editor sections"
            className="grid grid-cols-4 gap-1 rounded-2xl border border-[#23263A] bg-[#11131E] p-1 text-xs"
          >
            {(
              [
                ['my-overlays', 'My Overlays', Layers],
                ['layer-edit', 'Edit', Sliders],
                ['add-source', 'Add', Plus],
                ['widgets', 'Widgets', MessageSquare],
                ['chat-settings', 'Chat', MessageSquare],
                ['alerts', 'Alerts', Bell],
                ['screen-settings', 'Screen', Settings2],
              ] as const
            ).map(([id, label, Icon]) => {
              const active = deckTab === id;
              return (
                <button
                  key={id}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  data-testid={`overlay-deck-tab-${id}`}
                  onClick={() => setDeckTab(id)}
                  className={`inline-flex min-h-[42px] items-center justify-center gap-1.5 rounded-xl px-2 py-2 text-[11px] font-bold transition-colors whitespace-nowrap cursor-pointer ${
                    active
                      ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                      : 'text-[#94A3B8] hover:bg-[#191C2C] hover:text-white'
                  }`}
                >
                  <Icon className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">{label}</span>
                </button>
              );
            })}
          </div>

          {/* TAB 1: MY OVERLAYS (Source Cards with Instant ON/OFF Toggle) */}
          {deckTab === 'my-overlays' && (
            <section
              data-testid="overlay-deck-my-overlays"
              className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3"
            >
              <div className="flex items-center justify-between gap-2 border-b border-[#1E2235] pb-2.5">
                <div>
                  <h2 className="text-sm font-bold text-white">
                    My Studio Overlays ({overlays.length})
                  </h2>
                  <p className="text-[11px] text-[#94A3B8]">
                    Tap a card to select, or toggle ON/OFF live on stream.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setDeckTab('add-source')}
                  className="inline-flex min-h-[36px] items-center gap-1 rounded-xl bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] px-3 py-1.5 text-xs font-bold text-white hover:opacity-95 cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" />
                  <span>Add</span>
                </button>
              </div>

              {stackTopFirst.length === 0 ? (
                <div className="rounded-xl border border-dashed border-[#2A2F46] bg-[#0B0D16] p-6 text-center text-xs text-[#94A3B8]">
                  No overlay layers yet. Tap <span className="font-bold text-white">Add</span> or pick a Quick Layout.
                </div>
              ) : (
                <div className="space-y-2 max-h-[440px] overflow-y-auto pr-0.5">
                  {stackTopFirst.map((layer, idx) => {
                    const isSelected = selectedLayer?.id === layer.id;
                    const srcType = resolveLayerSourceType(layer);
                    const compat = compatibilityById.get(layer.id);
                    return (
                      <div
                        key={layer.id}
                        data-testid={`overlay-layer-card-${layer.id}`}
                        onClick={() => setSelectedId(layer.id)}
                        className={`flex items-center justify-between gap-2.5 rounded-xl border px-3 py-2.5 transition-colors cursor-pointer ${
                          isSelected
                            ? 'border-[#22D3EE] bg-[#102030]'
                            : 'border-[#202438] bg-[#0B0D16] hover:border-[#343A59]'
                        }`}
                      >
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="font-mono text-[10px] font-bold text-[#C084FC]">
                              L{layer.zIndex + 1}
                            </span>
                            <span className="truncate text-xs font-bold text-white">
                              {layer.title}
                            </span>
                            <span className="font-mono text-[10px] text-[#22D3EE]">{srcType}</span>
                            {layer.locked && (
                              <span className="font-mono text-[9px] text-[#F472B6]">LOCKED</span>
                            )}
                            {compat && compat.status !== 'COMPATIBLE' && (
                              <span className="font-mono text-[9px] text-[#FBBF24]">
                                {compat.status === 'DEGRADED_OPTIMIZED'
                                  ? '30fps Safe'
                                  : compat.status === 'PERMISSION_REQUIRED'
                                    ? 'Needs Permission'
                                    : 'Check URL'}
                              </span>
                            )}
                          </div>
                          <div className="mt-0.5 truncate font-mono text-[10px] text-[#94A3B8] tabular-nums">
                            {layer.xPercent}%,{layer.yPercent}% · {Math.round(layer.opacity * 100)}% ·{' '}
                            {layer.content}
                          </div>
                        </div>

                        <div
                          className="flex items-center gap-1 shrink-0"
                          onClick={(e) => e.stopPropagation()}
                        >
                          <button
                            type="button"
                            disabled={Boolean(layer.locked)}
                            onClick={() => safeUpdate(layer.id, { visible: !layer.visible })}
                            aria-label={layer.visible ? `Hide ${layer.title}` : `Show ${layer.title}`}
                            className={`min-h-[32px] rounded-lg px-2.5 text-[10px] font-extrabold transition-colors disabled:opacity-40 cursor-pointer ${
                              layer.visible
                                ? 'bg-[#10B981]/20 text-[#34D399] border border-[#10B981]/40'
                                : 'bg-[#171A29] text-[#64748B] border border-[#262A40]'
                            }`}
                          >
                            {layer.visible ? 'ON' : 'OFF'}
                          </button>
                          <button
                            type="button"
                            disabled={idx === 0 || Boolean(layer.locked)}
                            onClick={() => safeMove(layer.id, 'UP')}
                            aria-label={`Bring ${layer.title} forward`}
                            className="rounded-lg border border-[#262A40] bg-[#151828] p-1.5 text-[#CBD5E1] disabled:opacity-35 hover:text-white cursor-pointer"
                          >
                            <ArrowUp className="h-3 w-3" />
                          </button>
                          <button
                            type="button"
                            disabled={idx === stackTopFirst.length - 1 || Boolean(layer.locked)}
                            onClick={() => safeMove(layer.id, 'DOWN')}
                            aria-label={`Send ${layer.title} backward`}
                            className="rounded-lg border border-[#262A40] bg-[#151828] p-1.5 text-[#CBD5E1] disabled:opacity-35 hover:text-white cursor-pointer"
                          >
                            <ArrowDown className="h-3 w-3" />
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setSelectedId(layer.id);
                              setDeckTab('layer-edit');
                            }}
                            aria-label={`Edit ${layer.title}`}
                            className="rounded-lg border border-[#7C3AED]/45 bg-[#1B1433] px-2 py-1 text-[10px] font-bold text-[#E9D5FF] hover:bg-[#251B47] cursor-pointer"
                          >
                            Edit
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          )}

          {/* TAB 2: LAYER EDIT (9-Point Anchor + Transform + Motion + Content) */}
          {deckTab === 'layer-edit' && (
            <section
              data-testid="overlay-deck-layer-edit"
              className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-4 text-xs"
            >
              {!selectedLayer ? (
                <div className="py-8 text-center space-y-3">
                  <div className="font-bold text-white">No Overlay Layer Selected</div>
                  <p className="text-[#94A3B8]">
                    Select an overlay on the stage or add a new text, image, or widget layer.
                  </p>
                  <button
                    type="button"
                    onClick={() => setDeckTab('add-source')}
                    className="inline-flex min-h-[40px] items-center gap-1.5 rounded-xl bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] px-4 py-2 font-bold text-white cursor-pointer"
                  >
                    <Plus className="h-4 w-4" />
                    <span>Add Overlay Source</span>
                  </button>
                </div>
              ) : (
                <>
                  <div className="flex items-center justify-between gap-2 border-b border-[#1E2235] pb-2.5">
                    <div className="min-w-0">
                      <h2 className="text-sm font-bold text-white truncate">
                        {selectedLayer.title}
                      </h2>
                      <div className="font-mono text-[10px] text-[#22D3EE]">
                        {resolveLayerSourceType(selectedLayer)} · Safe Margin {screenSettings.safeMarginPercent}%
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <button
                        type="button"
                        data-testid="overlay-reset-transform-btn"
                        disabled={Boolean(selectedLayer.locked)}
                        onClick={() =>
                          safeUpdate(selectedLayer.id, {
                            xPercent: 6,
                            yPercent: 10,
                            widthPercent: 34,
                            heightPercent: 16,
                            scale: 1,
                            rotationDeg: 0,
                            opacity: 1,
                          })
                        }
                        className="rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-1 text-[11px] font-semibold text-[#CBD5E1] hover:border-[#22D3EE] hover:text-white disabled:opacity-40 cursor-pointer"
                      >
                        Reset
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          safeUpdate(selectedLayer.id, { locked: !selectedLayer.locked })
                        }
                        className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] font-bold cursor-pointer ${
                          selectedLayer.locked
                            ? 'border-[#8B5CF6] bg-[#8B5CF6]/20 text-[#E9D5FF]'
                            : 'border-[#262A40] bg-[#0B0D16] text-[#CBD5E1] hover:text-white'
                        }`}
                      >
                        {selectedLayer.locked ? (
                          <Lock className="h-3 w-3" />
                        ) : (
                          <Unlock className="h-3 w-3" />
                        )}
                        <span>{selectedLayer.locked ? 'Locked' : 'Lock'}</span>
                      </button>
                    </div>
                  </div>

                  {/* 9-Point Screen Anchor Grid + Fit Full Width */}
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between text-[11px] text-[#94A3B8]">
                      <span>Screen Position Anchor</span>
                      <button
                        type="button"
                        disabled={Boolean(selectedLayer.locked)}
                        onClick={() =>
                          safeUpdate(selectedLayer.id, {
                            xPercent: screenSettings.safeMarginPercent,
                            widthPercent: 100 - screenSettings.safeMarginPercent * 2,
                          })
                        }
                        className="font-semibold text-[#22D3EE] hover:underline disabled:opacity-40 cursor-pointer"
                      >
                        Fit Safe Width
                      </button>
                    </div>
                    <div className="grid grid-cols-3 gap-1.5">
                      {ANCHOR_GRID.map((anchor) => (
                        <button
                          key={anchor.id}
                          type="button"
                          data-testid={`anchor-${anchor.id.toLowerCase()}`}
                          disabled={Boolean(selectedLayer.locked)}
                          onClick={() =>
                            safeUpdate(
                              selectedLayer.id,
                              computeAnchorPosition(
                                anchor.id,
                                selectedLayer.widthPercent ?? 34,
                                selectedLayer.heightPercent ?? 16,
                                screenSettings.safeMarginPercent,
                              ),
                            )
                          }
                          className="min-h-[34px] rounded-lg border border-[#24283D] bg-[#0B0D16] py-1.5 text-[11px] font-semibold text-[#CBD5E1] hover:border-[#22D3EE]/60 hover:text-white disabled:opacity-40 cursor-pointer"
                        >
                          {anchor.label}
                        </button>
                      ))}
                    </div>
                  </div>

                  {/* Sliders: X / Y / W / H / Opacity / Scale / Rotation */}
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <div className="mb-1 flex justify-between text-[#94A3B8]">
                        <span>Position X</span>
                        <span className="font-mono text-white tabular-nums">
                          {selectedLayer.xPercent}%
                        </span>
                      </div>
                      <input
                        aria-label="Position X"
                        type="range"
                        min={0}
                        max={92}
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.xPercent}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, { xPercent: Number(e.target.value) })
                        }
                        className="w-full accent-[#22D3EE]"
                      />
                    </div>
                    <div>
                      <div className="mb-1 flex justify-between text-[#94A3B8]">
                        <span>Position Y</span>
                        <span className="font-mono text-white tabular-nums">
                          {selectedLayer.yPercent}%
                        </span>
                      </div>
                      <input
                        aria-label="Position Y"
                        type="range"
                        min={0}
                        max={92}
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.yPercent}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, { yPercent: Number(e.target.value) })
                        }
                        className="w-full accent-[#22D3EE]"
                      />
                    </div>
                    <div>
                      <div className="mb-1 flex justify-between text-[#94A3B8]">
                        <span>Width</span>
                        <span className="font-mono text-white tabular-nums">
                          {selectedLayer.widthPercent ?? 36}%
                        </span>
                      </div>
                      <input
                        aria-label="Width"
                        type="range"
                        min={10}
                        max={100}
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.widthPercent ?? 36}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, { widthPercent: Number(e.target.value) })
                        }
                        className="w-full accent-[#8B5CF6]"
                      />
                    </div>
                    <div>
                      <div className="mb-1 flex justify-between text-[#94A3B8]">
                        <span>Height</span>
                        <span className="font-mono text-white tabular-nums">
                          {selectedLayer.heightPercent ?? 16}%
                        </span>
                      </div>
                      <input
                        aria-label="Height"
                        type="range"
                        min={6}
                        max={100}
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.heightPercent ?? 16}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, { heightPercent: Number(e.target.value) })
                        }
                        className="w-full accent-[#8B5CF6]"
                      />
                    </div>
                  </div>

                  <div className="space-y-2.5">
                    <div>
                      <div className="mb-1 flex justify-between text-[#94A3B8]">
                        <span>Opacity</span>
                        <span className="font-mono text-white tabular-nums">
                          {Math.round(selectedLayer.opacity * 100)}%
                        </span>
                      </div>
                      <input
                        aria-label="Opacity"
                        type="range"
                        min={10}
                        max={100}
                        disabled={Boolean(selectedLayer.locked)}
                        value={Math.round(selectedLayer.opacity * 100)}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, { opacity: Number(e.target.value) / 100 })
                        }
                        className="w-full accent-[#22D3EE]"
                      />
                    </div>
                    <div className="grid grid-cols-2 gap-3">
                      <div>
                        <div className="mb-1 flex justify-between text-[#94A3B8]">
                          <span>Scale</span>
                          <span className="font-mono text-white tabular-nums">
                            {Math.round(selectedLayer.scale * 100)}%
                          </span>
                        </div>
                        <input
                          aria-label="Scale"
                          type="range"
                          min={25}
                          max={250}
                          step={5}
                          disabled={Boolean(selectedLayer.locked)}
                          value={Math.round(selectedLayer.scale * 100)}
                          onChange={(e) =>
                            safeUpdate(selectedLayer.id, { scale: Number(e.target.value) / 100 })
                          }
                          className="w-full accent-[#EC4899]"
                        />
                      </div>
                      <div>
                        <div className="mb-1 flex items-center justify-between text-[#94A3B8]">
                          <span className="inline-flex items-center gap-1">
                            <RotateCw className="h-3 w-3 text-[#C084FC]" />
                            Rotate
                          </span>
                          <span className="font-mono text-white tabular-nums">
                            {selectedLayer.rotationDeg}°
                          </span>
                        </div>
                        <input
                          aria-label="Rotation"
                          type="range"
                          min={-180}
                          max={180}
                          disabled={Boolean(selectedLayer.locked)}
                          value={selectedLayer.rotationDeg}
                          onChange={(e) =>
                            safeUpdate(selectedLayer.id, { rotationDeg: Number(e.target.value) })
                          }
                          className="w-full accent-[#C084FC]"
                        />
                      </div>
                    </div>
                  </div>

                  {/* Entrance / Exit / Loop Animations */}
                  <div className="grid grid-cols-3 gap-2 border-t border-[#1E2235] pt-3">
                    <div>
                      <label className="mb-1 block text-[11px] text-[#94A3B8]">In FX</label>
                      <select
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.transition}
                        onChange={(e) => {
                          safeUpdate(selectedLayer.id, {
                            transition: e.target.value as OverlayTransition,
                          });
                          setAnimationEpoch((n) => n + 1);
                        }}
                        className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2 py-1.5 text-white"
                      >
                        {TRANSITION_OPTIONS.map((opt) => (
                          <option key={opt.value} value={opt.value}>
                            {opt.label}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div>
                      <label className="mb-1 block text-[11px] text-[#94A3B8]">Out FX</label>
                      <select
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.exitTransition ?? 'FADE_OUT'}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, {
                            exitTransition: e.target.value as ExitAnimationType,
                          })
                        }
                        className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2 py-1.5 text-white"
                      >
                        {EXIT_ANIMATIONS.map((opt) => (
                          <option key={opt.value} value={opt.value}>
                            {opt.label}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div>
                      <label className="mb-1 block text-[11px] text-[#94A3B8]">Loop</label>
                      <select
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.loopAnimation ?? 'NONE'}
                        onChange={(e) =>
                          safeUpdate(selectedLayer.id, {
                            loopAnimation: e.target.value as LoopAnimationType,
                          })
                        }
                        className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2 py-1.5 text-white"
                      >
                        {LOOP_ANIMATIONS.map((opt) => (
                          <option key={opt.value} value={opt.value}>
                            {opt.label}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>

                  {/* Text / Subtext / QR URL Editor */}
                  <div className="space-y-2 border-t border-[#1E2235] pt-3">
                    <div>
                      <label className="mb-1 block text-[11px] text-[#94A3B8]">
                        Headline / Text
                      </label>
                      <input
                        type="text"
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.content}
                        onChange={(e) => safeUpdate(selectedLayer.id, { content: e.target.value })}
                        className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                      />
                    </div>
                    <div>
                      <label className="mb-1 block text-[11px] text-[#94A3B8]">
                        Subtext / Social Tag
                      </label>
                      <input
                        type="text"
                        disabled={Boolean(selectedLayer.locked)}
                        value={selectedLayer.subtext}
                        onChange={(e) => safeUpdate(selectedLayer.id, { subtext: e.target.value })}
                        className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                      />
                    </div>
                    {resolveLayerSourceType(selectedLayer) === 'QR_CODE' && (
                      <div>
                        <label className="mb-1 block text-[11px] text-[#94A3B8]">
                          QR Target Link
                        </label>
                        <input
                          type="text"
                          disabled={Boolean(selectedLayer.locked)}
                          value={selectedLayer.qrPayload ?? ''}
                          onChange={(e) =>
                            safeUpdate(selectedLayer.id, { qrPayload: e.target.value })
                          }
                          className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 font-mono text-white focus:border-[#22D3EE] focus:outline-none"
                        />
                      </div>
                    )}
                  </div>
                </>
              )}
            </section>
          )}

          {/* TAB 3: ADD SOURCE (Mobile-Studio Media, Text, Widgets, Upload) */}
          {deckTab === 'add-source' && (
            <div data-testid="overlay-deck-add-source" className="space-y-3 text-xs">
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-2.5">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-bold text-white">Upload Media from Device</h2>
                  <span className="font-mono text-[10px] text-[#22D3EE]">PNG · GIF · MP4 · WAV</span>
                </div>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/png,image/jpeg,image/gif,video/mp4,video/webm,audio/wav,audio/mpeg"
                  onChange={handleFileUpload}
                  className="hidden"
                />
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  className="inline-flex min-h-[44px] w-full items-center justify-center gap-2 rounded-xl border border-[#22D3EE]/50 bg-[#0A1E29] px-4 py-2 font-bold text-[#22D3EE] hover:bg-[#0E2B3A] cursor-pointer"
                >
                  <Upload className="h-4 w-4" />
                  <span>Choose Photo, Sticker GIF, Video or Audio</span>
                </button>
                {uploadError && <div className="text-[#FCA5A5]">{uploadError}</div>}
              </section>

              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h2 className="text-sm font-bold text-white">Add Studio Source</h2>
                  <div className="flex flex-wrap gap-1">
                    {(
                      [
                        ['ALL', 'All'],
                        ['TEXT', 'Text'],
                        ['IMAGE', 'Media'],
                        ['LIVE_FEED', 'Widgets'],
                        ['VIDEO', 'Video'],
                        ['AUDIO', 'Audio'],
                      ] as ReadonlyArray<[SourceCategoryFilter, string]>
                    ).map(([cat, label]) => (
                      <button
                        key={cat}
                        type="button"
                        onClick={() => setSourceFilter(cat)}
                        className={`rounded-lg px-2 py-1 text-[10px] font-bold cursor-pointer ${
                          sourceFilter === cat
                            ? 'bg-[#8B5CF6] text-white'
                            : 'bg-[#0B0D16] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="grid grid-cols-3 gap-1.5">
                  {filteredSources.map((src) => (
                    <button
                      key={src.type}
                      type="button"
                      onClick={() => setSourceType(src.type)}
                      className={`min-h-[38px] rounded-xl border px-2 py-1.5 text-[11px] font-bold cursor-pointer ${
                        sourceType === src.type
                          ? 'border-[#22D3EE] bg-[#0D2534] text-[#22D3EE]'
                          : 'border-[#24283D] bg-[#0B0D16] text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      {src.shortLabel}
                    </button>
                  ))}
                </div>

                {(sourceType === 'TEXT' || sourceType === 'LOGO') && (
                  <div className="space-y-1.5">
                    <label className="block text-[11px] text-[#94A3B8]">Text Style Template</label>
                    <div className="grid grid-cols-2 gap-1.5">
                      {ANIMATED_TEXT_STYLES.map((st) => (
                        <button
                          key={st.style}
                          type="button"
                          onClick={() => {
                            setTextStyle(st.style);
                            setNewContent(st.defaultHeadline);
                            setNewSubtext(st.defaultSubtext);
                          }}
                          className={`rounded-xl border px-2.5 py-2 text-left text-[11px] font-semibold cursor-pointer ${
                            textStyle === st.style
                              ? 'border-[#EC4899] bg-[#25122D] text-white'
                              : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8] hover:text-white'
                          }`}
                        >
                          {st.label}
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                <form onSubmit={handleAddCreatorSource} className="space-y-2">
                  <input
                    type="text"
                    value={newTitle}
                    onChange={(e) => setNewTitle(e.target.value)}
                    placeholder="Overlay Name (e.g. Live Chat Box or Sponsor QR)"
                    className="w-full rounded-xl border border-[#262A40] bg-[#0B0D16] px-3 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                  />
                  <input
                    type="text"
                    value={newContent}
                    onChange={(e) => setNewContent(e.target.value)}
                    placeholder="Display Headline / Text"
                    className="w-full rounded-xl border border-[#262A40] bg-[#0B0D16] px-3 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                  />
                  <input
                    type="text"
                    value={newSubtext}
                    onChange={(e) => setNewSubtext(e.target.value)}
                    placeholder="Subtitle / @username"
                    className="w-full rounded-xl border border-[#262A40] bg-[#0B0D16] px-3 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                  />
                  {sourceType !== 'TEXT' && sourceType !== 'LOGO' && (
                    <input
                      type="text"
                      value={newUriOrQr}
                      onChange={(e) => setNewUriOrQr(e.target.value)}
                      placeholder={
                        sourceType === 'QR_CODE'
                          ? 'https://tgkstudio.app/@tgkstudio'
                          : sourceType === 'WEB_WIDGET'
                            ? 'https://tgkstudio.app/widgets/alerts'
                            : sourceType === 'EXTERNAL_RTMP'
                              ? 'rtmps://ingest.tgkstudio.app/live/cam2'
                              : 'content://media/external/...'
                      }
                      className="w-full rounded-xl border border-[#262A40] bg-[#0B0D16] px-3 py-2 font-mono text-white focus:border-[#22D3EE] focus:outline-none"
                    />
                  )}
                  <button
                    type="submit"
                    data-testid="overlay-submit-add-source-btn"
                    className="inline-flex min-h-[44px] w-full items-center justify-center gap-1.5 rounded-xl bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] py-2 font-bold text-white hover:opacity-95 cursor-pointer"
                  >
                    <Plus className="h-4 w-4" />
                    <span>Add {sourceType.replace(/_/g, ' ')} to Screen</span>
                  </button>
                </form>
              </section>
            </div>
          )}

          {/* TAB 4: WIDGETS (Widget Store - Chat, Alerts, Events, Goals, Labels, Browser) */}
          {deckTab === 'widgets' && (
            <div data-testid="overlay-deck-widgets" className="space-y-3 text-xs">
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <div>
                    <h2 className="text-sm font-bold text-white">Widget Store</h2>
                    <p className="text-[11px] text-[#94A3B8]">
                      Drag-and-drop ready widgets for StreamElements, Streamlabs &amp; custom overlays.
                    </p>
                  </div>
                  <span className="font-mono text-[10px] text-[#22D3EE]">6 Widgets</span>
                </div>

                <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
                  {[
                    {
                      id: 'chat_box',
                      label: 'Chat Box',
                      desc: 'Multi-platform, customizable font/color/animation',
                      icon: MessageSquare,
                      accent: '#22D3EE',
                    },
                    {
                      id: 'alert_box',
                      label: 'Alert Box',
                      desc: 'Follower/Sub/Donation with custom images/sounds',
                      icon: Sparkles,
                      accent: '#EC4899',
                    },
                    {
                      id: 'event_list',
                      label: 'Event List',
                      desc: 'Recent events scroll with auto-marquee',
                      icon: Layers,
                      accent: '#A855F7',
                    },
                    {
                      id: 'goal_bar',
                      label: 'Goal Bar',
                      desc: 'Progress bar with target amount',
                      icon: ArrowUp,
                      accent: '#10B981',
                    },
                    {
                      id: 'label',
                      label: 'Label',
                      desc: 'Custom text with entrance/exit/loop animation',
                      icon: Plus,
                      accent: '#F59E0B',
                    },
                    {
                      id: 'browser_source',
                      label: 'Browser Source',
                      desc: 'URL input for StreamElements/Streamlabs widgets',
                      icon: Monitor,
                      accent: '#8B5CF6',
                    },
                  ].map((widget) => (
                    <button
                      key={widget.id}
                      type="button"
                      onClick={() => handleAddWidget(widget.id)}
                      className="relative group rounded-xl border border-[#24283D] bg-[#0B0D16] p-3 text-left transition-all duration-200 hover:border-[#22D3EE]/50 hover:bg-[#0D1420] cursor-pointer"
                      style={{
                        boxShadow: '0 0 0 1px transparent',
                        transition: 'box-shadow 0.2s, border-color 0.2s, background-color 0.2s',
                      }}
                      onMouseEnter={(e) => {
                        e.currentTarget.style.boxShadow = `0 0 12px ${widget.accent}40, 0 0 24px ${widget.accent}20`;
                        e.currentTarget.style.borderColor = `${widget.accent}80`;
                      }}
                      onMouseLeave={(e) => {
                        e.currentTarget.style.boxShadow = '0 0 0 1px transparent';
                        e.currentTarget.style.borderColor = '#24283D';
                      }}
                    >
                      <div className="flex items-center gap-2 mb-2">
                        <div
                          className="inline-flex items-center justify-center h-8 w-8 rounded-lg"
                          style={{ backgroundColor: `${widget.accent}20` }}
                        >
                          <widget.icon className="h-4 w-4" style={{ color: widget.accent }} />
                        </div>
                        <span className="font-bold text-white truncate">{widget.label}</span>
                      </div>
                      <p className="text-[10px] text-[#64748B] line-clamp-2">{widget.desc}</p>
                      <div className="absolute bottom-2 right-2 opacity-0 group-hover:opacity-100 transition-opacity">
                        <span
                          className="inline-flex items-center gap-1 rounded-full bg-white/10 px-2 py-0.5 text-[9px] font-bold text-white"
                          style={{ borderColor: `${widget.accent}50` }}
                        >
                          <Plus className="h-2.5 w-2.5" style={{ color: widget.accent }} />
                          Add
                        </span>
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            </div>
          )}

          {/* TAB: SCREEN SETTINGS (Mobile Broadcast Overlay Screen Settings) */}
          {deckTab === 'screen-settings' && (
            <div data-testid="overlay-deck-screen-settings" className="space-y-3 text-xs">
              {/* 1. Floating Overlay Control Widget (Screen Live HUD) */}
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <h2 className="text-sm font-bold text-white">Floating Control Bubble</h2>
                    <p className="text-[11px] text-[#94A3B8]">
                      On-screen quick mute, timer &amp; live chat overlay during Screen Live.
                    </p>
                  </div>
                  <button
                    type="button"
                    data-testid="setting-floating-hud-toggle"
                    onClick={() =>
                      updateScreenSettings({
                        floatingHudEnabled: !screenSettings.floatingHudEnabled,
                      })
                    }
                    className={`min-h-[34px] rounded-xl px-3 font-extrabold cursor-pointer ${
                      screenSettings.floatingHudEnabled
                        ? 'bg-[#10B981]/20 text-[#34D399] border border-[#10B981]/45'
                        : 'bg-[#171A29] text-[#94A3B8] border border-[#262A40]'
                    }`}
                  >
                    {screenSettings.floatingHudEnabled ? 'ON' : 'OFF'}
                  </button>
                </div>

                <div className="grid grid-cols-3 gap-1.5">
                  {(['COMPACT', 'STANDARD', 'LARGE'] as ReadonlyArray<FloatingWidgetSize>).map(
                    (sz) => (
                      <button
                        key={sz}
                        type="button"
                        onClick={() => updateScreenSettings({ floatingHudSize: sz })}
                        className={`min-h-[36px] rounded-xl border py-1.5 text-[11px] font-bold cursor-pointer ${
                          screenSettings.floatingHudSize === sz
                            ? 'border-[#EC4899] bg-[#25122D] text-white'
                            : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {sz === 'COMPACT' ? 'Compact' : sz === 'LARGE' ? 'Large' : 'Standard'}
                      </button>
                    ),
                  )}
                </div>

                <div>
                  <div className="mb-1 flex justify-between text-[#94A3B8]">
                    <span>Bubble Opacity</span>
                    <span className="font-mono text-white tabular-nums">
                      {Math.round(screenSettings.floatingHudOpacity * 100)}%
                    </span>
                  </div>
                  <input
                    aria-label="Floating Bubble Opacity"
                    type="range"
                    min={30}
                    max={100}
                    value={Math.round(screenSettings.floatingHudOpacity * 100)}
                    onChange={(e) =>
                      updateScreenSettings({ floatingHudOpacity: Number(e.target.value) / 100 })
                    }
                    className="w-full accent-[#EC4899]"
                  />
                </div>

                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={() =>
                      updateScreenSettings({
                        floatingHudShowChat: !screenSettings.floatingHudShowChat,
                      })
                    }
                    className={`min-h-[38px] rounded-xl border px-3 py-1.5 text-left text-[11px] font-semibold cursor-pointer ${
                      screenSettings.floatingHudShowChat
                        ? 'border-[#22D3EE]/50 bg-[#0D2534] text-[#22D3EE]'
                        : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                    }`}
                  >
                    Chat Bubble: {screenSettings.floatingHudShowChat ? 'Shown' : 'Hidden'}
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      updateScreenSettings({
                        floatingHudAutoDim: !screenSettings.floatingHudAutoDim,
                      })
                    }
                    className={`min-h-[38px] rounded-xl border px-3 py-1.5 text-left text-[11px] font-semibold cursor-pointer ${
                      screenSettings.floatingHudAutoDim
                        ? 'border-[#8B5CF6]/55 bg-[#1B1433] text-[#E9D5FF]'
                        : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                    }`}
                  >
                    Auto-Dim Idle: {screenSettings.floatingHudAutoDim ? 'On' : 'Off'}
                  </button>
                </div>
              </section>

              {/* 2. Screen Cast Privacy Shield & Live Safety */}
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <h2 className="text-sm font-bold text-white">Privacy Shield &amp; Live Lock</h2>
                    <p className="text-[11px] text-[#94A3B8]">
                      Hide passwords, OTPs, or chats instantly when switching apps live.
                    </p>
                  </div>
                  <button
                    type="button"
                    data-testid="setting-privacy-shield-toggle"
                    onClick={() =>
                      updateScreenSettings({
                        privacyShieldActive: !screenSettings.privacyShieldActive,
                      })
                    }
                    className={`min-h-[34px] rounded-xl px-3 font-extrabold cursor-pointer ${
                      screenSettings.privacyShieldActive
                        ? 'bg-[#EF4444] text-white'
                        : 'bg-[#171A29] text-[#94A3B8] border border-[#262A40]'
                    }`}
                  >
                    {screenSettings.privacyShieldActive ? 'SHIELD ON' : 'OFF'}
                  </button>
                </div>

                <div>
                  <label className="mb-1 block text-[11px] text-[#94A3B8]">
                    Privacy Cover Message
                  </label>
                  <input
                    type="text"
                    value={screenSettings.privacyShieldMessage}
                    onChange={(e) =>
                      updateScreenSettings({ privacyShieldMessage: e.target.value })
                    }
                    className="w-full rounded-xl border border-[#262A40] bg-[#0B0D16] px-3 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
                  />
                </div>

                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <button
                    type="button"
                    onClick={() =>
                      updateScreenSettings({
                        touchLockDuringLive: !screenSettings.touchLockDuringLive,
                      })
                    }
                    className={`min-h-[38px] rounded-xl border px-3 py-1.5 text-left text-[11px] font-semibold cursor-pointer ${
                      screenSettings.touchLockDuringLive
                        ? 'border-[#8B5CF6]/60 bg-[#1B1433] text-[#E9D5FF]'
                        : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                    }`}
                  >
                    Touch Lock Overlays: {screenSettings.touchLockDuringLive ? 'Locked' : 'Unlocked'}
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      updateScreenSettings({
                        hideNotificationsWhileLive: !screenSettings.hideNotificationsWhileLive,
                      })
                    }
                    className={`min-h-[38px] rounded-xl border px-3 py-1.5 text-left text-[11px] font-semibold cursor-pointer ${
                      screenSettings.hideNotificationsWhileLive
                        ? 'border-[#22D3EE]/50 bg-[#0D2534] text-[#22D3EE]'
                        : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                    }`}
                  >
                    Do-Not-Disturb: {screenSettings.hideNotificationsWhileLive ? 'On' : 'Off'}
                  </button>
                </div>
              </section>

              {/* 3. Orientation Lock, Safe Zone & Snap Grid */}
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-3">
                <h2 className="text-sm font-bold text-white">Canvas Orientation &amp; Safe Zone</h2>

                <div className="grid grid-cols-3 gap-1.5">
                  {(
                    [
                      ['AUTO', 'Auto Rotate'],
                      ['LOCK_LANDSCAPE', 'Lock 16:9'],
                      ['LOCK_PORTRAIT', 'Lock 9:16'],
                    ] as ReadonlyArray<[OverlayScreenOrientationLock, string]>
                  ).map(([val, label]) => (
                    <button
                      key={val}
                      type="button"
                      onClick={() => updateScreenSettings({ orientationLock: val })}
                      className={`min-h-[36px] rounded-xl border py-1.5 text-[11px] font-bold cursor-pointer ${
                        screenSettings.orientationLock === val
                          ? 'border-[#22D3EE] bg-[#0D2534] text-[#22D3EE]'
                          : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <div className="mb-1 text-[11px] text-[#94A3B8]">Safe-Zone Margin</div>
                    <div className="grid grid-cols-4 gap-1">
                      {([0, 4, 6, 10] as const).map((m) => (
                        <button
                          key={m}
                          type="button"
                          onClick={() => updateScreenSettings({ safeMarginPercent: m })}
                          className={`rounded-lg border py-1.5 font-mono text-[10px] font-bold cursor-pointer ${
                            screenSettings.safeMarginPercent === m
                              ? 'border-[#22D3EE] bg-[#0D2534] text-[#22D3EE]'
                              : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                          }`}
                        >
                          {m}%
                        </button>
                      ))}
                    </div>
                  </div>
                  <div>
                    <div className="mb-1 text-[11px] text-[#94A3B8]">Snap Grid Step</div>
                    <div className="grid grid-cols-3 gap-1">
                      {([2, 5, 10] as const).map((step) => (
                        <button
                          key={step}
                          type="button"
                          onClick={() =>
                            updateScreenSettings({ snapToGrid: true, gridStepPercent: step })
                          }
                          className={`rounded-lg border py-1.5 font-mono text-[10px] font-bold cursor-pointer ${
                            screenSettings.snapToGrid && screenSettings.gridStepPercent === step
                              ? 'border-[#8B5CF6] bg-[#1B1433] text-[#E9D5FF]'
                              : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8]'
                          }`}
                        >
                          {step}%
                        </button>
                      ))}
                    </div>
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() =>
                    updateScreenSettings({ showLiveWatermark: !screenSettings.showLiveWatermark })
                  }
                  className="flex w-full items-center justify-between rounded-xl border border-[#24283D] bg-[#0B0D16] px-3 py-2 text-[11px] font-semibold text-[#CBD5E1] cursor-pointer"
                >
                  <span>TGK Studio Corner Watermark</span>
                  <span className={screenSettings.showLiveWatermark ? 'text-[#22D3EE]' : 'text-[#64748B]'}>
                    {screenSettings.showLiveWatermark ? 'Visible' : 'Hidden'}
                  </span>
                </button>
              </section>

              {/* 4. GPU Memory Budget & Expandable Android Media Compatibility */}
              <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    <Cpu className="h-4 w-4 text-[#22D3EE]" />
                    <span className="font-bold text-white">Overlay GPU Memory</span>
                  </div>
                  <span
                    className={`font-mono text-[11px] tabular-nums ${
                      memoryPlan.withinBudget ? 'text-[#22D3EE]' : 'text-[#FCA5A5]'
                    }`}
                  >
                    {memoryPlan.totalOptimizedMb.toFixed(1)} / {memoryPlan.budgetMb} MB
                  </span>
                </div>
                <div className="h-1.5 w-full overflow-hidden rounded-full bg-[#07080F]">
                  <div
                    className={`h-full rounded-full transition-all ${memoryBarWidthClass(memoryPlan.utilizationPercent)} ${
                      memoryPlan.withinBudget ? 'bg-[#22D3EE]' : 'bg-[#EF4444]'
                    }`}
                  />
                </div>
                {memoryPlan.warning && (
                  <p className="text-[11px] text-[#FCA5A5]">{memoryPlan.warning}</p>
                )}

                <button
                  type="button"
                  onClick={() => setShowAdvancedCompat((prev) => !prev)}
                  className="inline-flex items-center gap-1.5 text-[11px] font-bold text-[#C084FC] hover:text-white cursor-pointer"
                >
                  <ShieldCheck className="h-3.5 w-3.5" />
                  <span>
                    {showAdvancedCompat
                      ? 'Hide Android Media Permissions & Asset Licenses'
                      : 'Android Media Permissions & Asset Licenses'}
                  </span>
                </button>

                {showAdvancedCompat && (
                  <div className="space-y-3 border-t border-[#1E2235] pt-3">
                    <div className="grid grid-cols-2 gap-1.5">
                      {(
                        [
                          ['readMediaImages', 'READ_MEDIA_IMAGES'],
                          ['readMediaVideo', 'READ_MEDIA_VIDEO'],
                          ['readMediaAudio', 'READ_MEDIA_AUDIO'],
                          ['readMediaVisualUserSelected', 'PHOTO_PICKER'],
                        ] as const
                      ).map(([key, label]) => (
                        <button
                          key={key}
                          type="button"
                          onClick={() =>
                            setPermissions((prev) => ({ ...prev, [key]: !prev[key] }))
                          }
                          className={`rounded-lg border px-2 py-1.5 text-left font-mono text-[10px] cursor-pointer ${
                            permissions[key]
                              ? 'border-[#22D3EE]/50 bg-[#0D2534] text-[#22D3EE]'
                              : 'border-[#EF4444]/50 bg-[#EF4444]/10 text-[#FCA5A5]'
                          }`}
                        >
                          {permissions[key] ? 'OK · ' : 'OFF · '}
                          {label}
                        </button>
                      ))}
                    </div>

                    <div className="space-y-1.5">
                      {LICENSED_ASSET_CATALOG.map((asset) => (
                        <div
                          key={asset.id}
                          className="flex items-center justify-between gap-2 rounded-lg border border-[#202438] bg-[#0B0D16] px-2.5 py-1.5"
                        >
                          <div className="min-w-0">
                            <div className="truncate font-semibold text-white">{asset.title}</div>
                            <div className="font-mono text-[9px] text-[#22D3EE]">
                              {asset.licenseId}
                            </div>
                          </div>
                          <span className="shrink-0 font-mono text-[9px] text-[#34D399]">
                            SAFE OK
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </section>
            </div>
          )}

          {/* TAB: CHAT SETTINGS */}
          {deckTab === 'chat-settings' && (
            <ChatSettingsPanel
              selectedLayer={selectedLayer}
              onUpdateLayer={safeUpdate}
              overlays={overlays}
            />
          )}

          {/* TAB: ALERTS (Alert Manager) */}
          {deckTab === 'alerts' && (
            <AlertManagerPanel
              alertConfigs={alertConfigs}
              onUpdateAlertConfig={handleUpdateAlertConfig}
              onAddCustomAlert={handleAddCustomAlert}
              onTestAlert={handleTestAlert}
              maxQueue={maxQueue}
              onMaxQueueChange={setMaxQueue}
              testMode={testMode}
              onTestModeChange={setTestMode}
              showCustomForm={showCustomForm}
              setShowCustomForm={setShowCustomForm}
              editingAlertId={editingAlertId}
              setEditingAlertId={setEditingAlertId}
            />
          )}
        </div>
      </div>
    </div>
  );
};

// ============================================
// ALERT MANAGER PANEL COMPONENT
// ============================================

interface AlertManagerPanelProps {
  alertConfigs: AlertConfig[];
  onUpdateAlertConfig: (id: string, patch: Partial<AlertConfig>) => void;
  onAddCustomAlert: () => void;
  onTestAlert: (config: AlertConfig) => void;
  maxQueue: number;
  onMaxQueueChange: (value: number) => void;
  testMode: boolean;
  onTestModeChange: (enabled: boolean) => void;
  // State setters from parent
  showCustomForm: boolean;
  setShowCustomForm: (show: boolean) => void;
  editingAlertId: string | null;
  setEditingAlertId: (id: string | null) => void;
}

const ALERT_TYPE_ICONS: Record<AlertType, React.ReactNode> = {
  FOLLOW: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M23 21v-2a4 4 0 0 0-3-3.87" /><path d="M16 3.13a4 4 0 0 1 0 7.75" /></svg>,
  SUBSCRIPTION: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 15V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10" /><path d="M7 15h10" /><path d="M12 15v6" /></svg>,
  DONATION: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" /></svg>,
  CHEER: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" /></svg>,
  RAID: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" /><polyline points="17 8 12 3 7 8" /><line x1="12" y1="3" x2="12" y2="15" /></svg>,
  HOST: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="3" width="20" height="14" rx="2" ry="2" /><path d="M8 21h8" /><path d="M12 17v4" /></svg>,
  CUSTOM: <svg className="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="3" y="3" width="18" height="18" rx="2" ry="2" /><path d="M9 9h6" /><path d="M12 6v6" /></svg>,
};

const ALERT_TYPE_ACCENTS: Record<AlertType, string> = {
  FOLLOW: '#22D3EE',
  SUBSCRIPTION: '#A855F7',
  DONATION: '#10B981',
  CHEER: '#F59E0B',
  RAID: '#EC4899',
  HOST: '#C084FC',
  CUSTOM: '#8B5CF6',
};

const ANIMATION_OPTIONS: ReadonlyArray<{ value: AlertAnimationType; label: string }> = [
  { value: 'FADE', label: 'Fade In/Out' },
  { value: 'SLIDE', label: 'Slide' },
  { value: 'POP', label: 'Pop / Scale' },
  { value: 'SHAKE', label: 'Shake' },
];

const CHAT_ANIMATION_OPTIONS: ReadonlyArray<{ value: string; label: string }> = [
  { value: 'FADE', label: 'Fade In/Out' },
  { value: 'SLIDE_UP', label: 'Slide Up' },
  { value: 'SLIDE_LEFT', label: 'Slide Left' },
  { value: 'POP', label: 'Pop / Scale' },
  { value: 'NONE', label: 'None (Instant)' },
];

const FONT_OPTIONS: ReadonlyArray<{ value: string; label: string }> = [
  { value: 'Inter, system-ui, sans-serif', label: 'Inter (Default)' },
  { value: '"Space Grotesk", sans-serif', label: 'Space Grotesk' },
  { value: '"JetBrains Mono", monospace', label: 'JetBrains Mono' },
  { value: '"Rajdhani", sans-serif', label: 'Rajdhani' },
  { value: '"Orbitron", sans-serif', label: 'Orbitron' },
  { value: '"Rubik", sans-serif', label: 'Rubik' },
  { value: '"Exo 2", sans-serif', label: 'Exo 2' },
  { value: 'Georgia, serif', label: 'Georgia' },
];

const CHAT_FONT_OPTIONS: ReadonlyArray<{ value: string; label: string }> = [
  { value: 'Inter, system-ui, sans-serif', label: 'Inter (Default)' },
  { value: '"Space Grotesk", sans-serif', label: 'Space Grotesk' },
  { value: '"JetBrains Mono", monospace', label: 'JetBrains Mono' },
  { value: '"Rajdhani", sans-serif', label: 'Rajdhani' },
  { value: '"Orbitron", sans-serif', label: 'Orbitron' },
  { value: '"IBM Plex Sans", sans-serif', label: 'IBM Plex Sans' },
  { value: '"DM Sans", sans-serif', label: 'DM Sans' },
  { value: '"Poppins", sans-serif', label: 'Poppins' },
  { value: '"Roboto", sans-serif', label: 'Roboto' },
  { value: '"Nunito", sans-serif', label: 'Nunito' },
  { value: 'system-ui, sans-serif', label: 'System UI' },
];

const POSITION_GRID: ReadonlyArray<{ id: OverlayAnchorPoint; label: string }> = [
  { id: 'TOP_LEFT', label: 'TL' },
  { id: 'TOP_CENTER', label: 'TC' },
  { id: 'TOP_RIGHT', label: 'TR' },
  { id: 'MID_LEFT', label: 'ML' },
  { id: 'CENTER', label: 'Center' },
  { id: 'MID_RIGHT', label: 'MR' },
  { id: 'BOTTOM_LEFT', label: 'BL' },
  { id: 'BOTTOM_CENTER', label: 'BC' },
  { id: 'BOTTOM_RIGHT', label: 'BR' },
];

function AlertManagerPanel({
  alertConfigs,
  onUpdateAlertConfig,
  onAddCustomAlert,
  onTestAlert,
  maxQueue,
  onMaxQueueChange,
  testMode,
  onTestModeChange,
  showCustomForm,
  setShowCustomForm,
  editingAlertId,
  setEditingAlertId,
}: AlertManagerPanelProps) {
  const [customAlertForm, setCustomAlertForm] = useState<Partial<AlertConfig>>({
    type: 'CUSTOM',
    label: 'Custom Alert',
    enabled: true,
    animation: 'POP',
    durationMs: 600,
    holdTimeMs: 3500,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 28,
    fontColor: '#8B5CF6',
    position: 'TOP_CENTER',
    template: '{{name}}: {{message}}',
    filterMinAmount: undefined,
    filterSubTier: undefined,
  });

  const handleEditAlert = (alert: AlertConfig) => {
    setEditingAlertId(alert.id);
    setShowCustomForm(false);
  };

  const handleSaveEdit = (id: string, patch: Partial<AlertConfig>) => {
    onUpdateAlertConfig(id, patch);
    setEditingAlertId(null);
  };

  const handleTestClick = (alert: AlertConfig) => {
    onTestAlert(alert);
  };

  const handleSaveCustom = () => {
    const newAlert: AlertConfig = {
      id: `alert-custom-${Date.now()}`,
      type: 'CUSTOM',
      label: customAlertForm.label ?? 'Custom Alert',
      enabled: customAlertForm.enabled ?? true,
      imageUrl: customAlertForm.imageUrl ?? null,
      imageFileName: customAlertForm.imageFileName ?? null,
      soundUrl: customAlertForm.soundUrl ?? null,
      soundFileName: customAlertForm.soundFileName ?? null,
      animation: customAlertForm.animation ?? 'POP',
      durationMs: customAlertForm.durationMs ?? 600,
      holdTimeMs: customAlertForm.holdTimeMs ?? 3500,
      fontFamily: customAlertForm.fontFamily ?? 'Inter, system-ui, sans-serif',
      fontSize: customAlertForm.fontSize ?? 28,
      fontColor: customAlertForm.fontColor ?? '#8B5CF6',
      position: customAlertForm.position ?? 'TOP_CENTER',
      template: customAlertForm.template ?? '{{name}}: {{message}}',
      filterMinAmount: customAlertForm.filterMinAmount,
      filterSubTier: customAlertForm.filterSubTier,
    };
    onUpdateAlertConfig(newAlert.id, newAlert as Partial<AlertConfig>);
    setShowCustomForm(false);
    setCustomAlertForm({
      type: 'CUSTOM',
      label: 'Custom Alert',
      enabled: true,
      animation: 'POP',
      durationMs: 600,
      holdTimeMs: 3500,
      fontFamily: 'Inter, system-ui, sans-serif',
      fontSize: 28,
      fontColor: '#8B5CF6',
      position: 'TOP_CENTER',
      template: '{{name}}: {{message}}',
    });
  };

  const renderAlertRow = (alert: AlertConfig, index: number) => {
    const isEditing = editingAlertId === alert.id;
    const accent = ALERT_TYPE_ACCENTS[alert.type];
    const Icon = ALERT_TYPE_ICONS[alert.type];

    if (isEditing) {
      return (
        <AlertEditModal
          key={alert.id}
          alert={alert}
          accent={accent}
          onSave={(patch) => handleSaveEdit(alert.id, patch)}
          onCancel={() => setEditingAlertId(null)}
          onTest={() => handleTestClick(alert)}
        />
      );
    }

    return (
      <div
        key={alert.id}
        className="flex items-center gap-3 rounded-xl border border-[#24283D] bg-[#0B0D16] p-3 transition-all hover:border-[#22D3EE]/30"
        style={{ boxShadow: `0 0 0 1px ${accent}20` }}
      >
        <div className="flex items-center justify-center w-10 h-10 rounded-lg shrink-0" style={{ backgroundColor: `${accent}20` }}>
          {Icon}
        </div>

        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2">
            <span className="font-bold text-white truncate">{alert.label}</span>
            <span className="font-mono text-[10px] px-1.5 py-0.5 rounded text-white" style={{ backgroundColor: `${accent}30`, color: accent }}>
              {alert.type}
            </span>
          </div>
          <div className="text-[10px] text-[#64748B] truncate font-mono">
            {alert.template}
          </div>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <PremiumToggle
            checked={alert.enabled}
            onChange={(checked) => onUpdateAlertConfig(alert.id, { enabled: checked })}
            size="sm"
          />

          <PremiumButton
            variant="ghost"
            size="sm"
            onClick={() => handleEditAlert(alert)}
            iconLeft={<Settings2 className="h-3.5 w-3.5" />}
          >
            Edit
          </PremiumButton>

          <PremiumButton
            variant="ghost"
            size="sm"
            onClick={() => handleTestClick(alert)}
            iconLeft={<Play className="h-3.5 w-3.5" />}
            style={{ color: accent }}
          >
            Test
          </PremiumButton>
        </div>
      </div>
    );
  };

  return (
    <section
      data-testid="overlay-deck-alerts"
      className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 space-y-4"
    >
      <div className="flex items-center justify-between gap-2 border-b border-[#1E2235] pb-2.5">
        <div>
          <h2 className="text-sm font-bold text-white">Alert Manager</h2>
          <p className="text-[11px] text-[#94A3B8]">
            Configure follower, sub, donation, cheer, raid, host &amp; custom alerts.
          </p>
        </div>
        <PremiumButton
          variant="primary"
          size="sm"
          onClick={onAddCustomAlert}
          iconLeft={<Plus className="h-3.5 w-3.5" />}
        >
          Add Custom Alert
        </PremiumButton>
      </div>

      {/* Settings Row */}
      <PremiumCard variant="glass" padding="md" className="space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div>
            <PremiumSlider
              label="Max Alert Queue"
              value={maxQueue}
              min={1}
              max={20}
              step={1}
              valueLabel={String(maxQueue)}
              onChange={onMaxQueueChange}
              unit="alerts"
            />
          </div>
          <div className="flex items-center justify-between">
            <div>
              <span className="font-semibold text-white">Test Mode</span>
              <p className="text-[11px] text-[#94A3B8]">Preview alerts without triggering live</p>
            </div>
            <PremiumToggle
              checked={testMode}
              onChange={onTestModeChange}
              size="md"
            />
          </div>
        </div>
      </PremiumCard>

      {/* Alert List */}
      <div className="space-y-2 max-h-[500px] overflow-y-auto pr-0.5">
        {alertConfigs.map((alert, index) => renderAlertRow(alert, index))}

        {showCustomForm && (
          <AlertEditModal
            key="new-custom"
            alert={customAlertForm as AlertConfig}
            accent="#8B5CF6"
            isNew={true}
            onSave={handleSaveCustom}
            onCancel={() => setShowCustomForm(false)}
            onFormChange={setCustomAlertForm}
          />
        )}
      </div>

      {alertConfigs.length === 0 && !showCustomForm && (
        <PremiumEmptyState
          icon={<Bell className="h-8 w-8" />}
          title="No Alerts Configured"
          description="Add your first custom alert or use the defaults for Follow, Sub, Donation, Cheer, Raid, and Host events."
          action={
            <PremiumButton variant="primary" onClick={onAddCustomAlert} iconLeft={<Plus className="h-4 w-4" />}>
              Create Alert
            </PremiumButton>
          }
        />
      )}
    </section>
  );
}

// ============================================
// CHAT SETTINGS PANEL COMPONENT
// ============================================

interface ChatSettingsPanelProps {
  selectedLayer: OverlayLayer | null;
  onUpdateLayer: (id: string, patch: Partial<OverlayLayer>) => void;
  overlays: OverlayLayer[];
}

const PLATFORM_OPTIONS: ReadonlyArray<{ value: string; label: string; color: string }> = [
  { value: 'youtube', label: 'YouTube', color: '#FF0000' },
  { value: 'facebook', label: 'Facebook', color: '#1877F2' },
  { value: 'combined', label: 'Combined', color: '#22D3EE' },
];

const BADGE_TYPES: ReadonlyArray<{ value: string; label: string; defaultColor: string }> = [
  { value: 'moderator', label: 'Moderator', defaultColor: '#10B981' },
  { value: 'subscriber', label: 'Subscriber', defaultColor: '#A855F7' },
  { value: 'vip', label: 'VIP', defaultColor: '#F59E0B' },
  { value: 'new_user', label: 'New User', defaultColor: '#22D3EE' },
  { value: 'founder', label: 'Founder', defaultColor: '#EC4899' },
];

function ChatSettingsPanel({ selectedLayer, onUpdateLayer, overlays }: ChatSettingsPanelProps) {
  const chatLayers = overlays.filter((l) => l.animatedTextStyle === 'CHAT');
  const targetLayer = selectedLayer && selectedLayer.animatedTextStyle === 'CHAT' ? selectedLayer : chatLayers[0];
  
  const defaults = {
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 14,
    fontColor: '#F8FAFC',
    backgroundColor: 'rgba(8, 9, 15, 0.85)',
    borderColor: '#22D3EE',
    borderWidth: 1,
    borderRadius: 8,
    animation: 'FADE',
    messageLifetime: 15,
    maxMessages: 50,
    slowMode: false,
    slowModeDelay: 5,
    showBadges: true,
    showTimestamps: true,
    showPlatformIcons: true,
    compactMode: false,
    badgeColors: {
      moderator: '#10B981',
      subscriber: '#A855F7',
      vip: '#F59E0B',
      new_user: '#22D3EE',
      founder: '#EC4899',
    },
    platformFilters: { youtube: true, facebook: true },
  };

  const config = targetLayer ? {
    fontFamily: (targetLayer as any).chatFontFamily ?? defaults.fontFamily,
    fontSize: (targetLayer as any).chatFontSize ?? defaults.fontSize,
    fontColor: (targetLayer as any).chatFontColor ?? defaults.fontColor,
    backgroundColor: (targetLayer as any).chatBackgroundColor ?? defaults.backgroundColor,
    borderColor: (targetLayer as any).chatBorderColor ?? defaults.borderColor,
    borderWidth: (targetLayer as any).chatBorderWidth ?? defaults.borderWidth,
    borderRadius: (targetLayer as any).chatBorderRadius ?? defaults.borderRadius,
    animation: (targetLayer as any).chatAnimation ?? defaults.animation,
    messageLifetime: (targetLayer as any).chatMessageLifetime ?? defaults.messageLifetime,
    maxMessages: (targetLayer as any).chatMaxMessages ?? defaults.maxMessages,
    slowMode: (targetLayer as any).chatSlowMode ?? defaults.slowMode,
    slowModeDelay: (targetLayer as any).chatSlowModeDelay ?? defaults.slowModeDelay,
    showBadges: (targetLayer as any).chatShowBadges ?? defaults.showBadges,
    showTimestamps: (targetLayer as any).chatShowTimestamps ?? defaults.showTimestamps,
    showPlatformIcons: (targetLayer as any).chatShowPlatformIcons ?? defaults.showPlatformIcons,
    compactMode: (targetLayer as any).chatCompactMode ?? defaults.compactMode,
    badgeColors: (targetLayer as any).chatBadgeColors ?? defaults.badgeColors,
    platformFilters: (targetLayer as any).chatPlatformFilters ?? defaults.platformFilters,
  } : defaults;

  const updateChatSetting = (key: string, value: any) => {
    if (!targetLayer) return;
    const patchKey = `chat${key.charAt(0).toUpperCase() + key.slice(1)}`;
    onUpdateLayer(targetLayer.id, { [patchKey]: value });
  };

  if (!targetLayer) {
    return (
      <div className="rounded-2xl border border-[#23263A] bg-[#11131E] p-8 text-center">
        <MessageSquare className="h-12 w-12 mx-auto text-[#64748B] mb-4" />
        <h3 className="text-lg font-bold text-white mb-2">No Chat Overlay Selected</h3>
        <p className="text-[#94A3B8] mb-4">Add a Chat widget from the <span className="text-[#22D3EE] font-bold">Widgets</span> tab, then select it to customize.</p>
        <button
          type="button"
          onClick={() => (document.querySelector('[data-testid="overlay-deck-tab-widgets"]') as HTMLElement | null)?.click()}
          className="inline-flex items-center gap-2 rounded-xl bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] px-4 py-2 font-bold text-white cursor-pointer"
        >
          <MessageSquare className="h-4 w-4" />
          <span>Go to Widgets</span>
        </button>
      </div>
    );
  }

  return (
    <div className="space-y-4 max-h-[600px] overflow-y-auto pr-2">
      {/* Platform Filter Tabs */}
      <div className="flex gap-1 rounded-xl border border-[#23263A] bg-[#11131E] p-1">
        {PLATFORM_OPTIONS.map((platform) => (
          <button
            key={platform.value}
            type="button"
            onClick={() => updateChatSetting('platformFilters', { ...config.platformFilters, [platform.value]: !config.platformFilters[platform.value] })}
            className={`flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-bold transition-colors ${
              config.platformFilters[platform.value]
                ? `bg-[${platform.color}]/20 text-white border border-[${platform.color}]/50`
                : 'text-[#94A3B8] hover:text-white'
            }`}
          >
            <span style={{ color: platform.color }}>{platform.label}</span>
            {config.platformFilters[platform.value] && <span className="text-[10px]">●</span>}
          </button>
        ))}
      </div>

      {/* Appearance Section */}
      <details className="group space-y-3 rounded-xl border border-[#23263A] bg-[#11131E] p-4 open">
        <summary className="flex items-center justify-between cursor-pointer font-bold text-white">
          <span>Appearance</span>
          <span className="text-[#8B5CF6]">▼</span>
        </summary>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Font Family</label>
            <select
              value={config.fontFamily}
              onChange={(e) => updateChatSetting('FontFamily', e.target.value)}
              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 text-xs text-white"
            >
              {CHAT_FONT_OPTIONS.map((f) => <option key={f.value} value={f.value}>{f.label}</option>)}
            </select>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Font Size</label>
            <input
              type="range"
              min={10}
              max={24}
              value={config.fontSize}
              onChange={(e) => updateChatSetting('FontSize', Number(e.target.value))}
              className="w-full accent-[#22D3EE]"
            />
            <span className="text-[10px] text-[#64748B]">{config.fontSize}px</span>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Font Color</label>
            <input
              type="color"
              value={config.fontColor}
              onChange={(e) => updateChatSetting('FontColor', e.target.value)}
              className="w-full h-10 rounded border border-[#2B354B] bg-[#11151E] cursor-pointer"
            />
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Background</label>
            <input
              type="color"
              value={config.backgroundColor}
              onChange={(e) => updateChatSetting('BackgroundColor', e.target.value)}
              className="w-full h-10 rounded border border-[#2B354B] bg-[#11151E] cursor-pointer"
            />
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Border Color</label>
            <input
              type="color"
              value={config.borderColor}
              onChange={(e) => updateChatSetting('BorderColor', e.target.value)}
              className="w-full h-10 rounded border border-[#2B354B] bg-[#11151E] cursor-pointer"
            />
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Border Width</label>
            <input
              type="range"
              min={0}
              max={4}
              step={1}
              value={config.borderWidth}
              onChange={(e) => updateChatSetting('BorderWidth', Number(e.target.value))}
              className="w-full accent-[#A855F7]"
            />
            <span className="text-[10px] text-[#64748B]">{config.borderWidth}px</span>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Border Radius</label>
            <input
              type="range"
              min={0}
              max={24}
              step={1}
              value={config.borderRadius}
              onChange={(e) => updateChatSetting('BorderRadius', Number(e.target.value))}
              className="w-full accent-[#A855F7]"
            />
            <span className="text-[10px] text-[#64748B]">{config.borderRadius}px</span>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Entry Animation</label>
            <select
              value={config.animation}
              onChange={(e) => updateChatSetting('Animation', e.target.value)}
              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 text-xs text-white"
            >
              {CHAT_ANIMATION_OPTIONS.map((a) => <option key={a.value} value={a.value}>{a.label}</option>)}
            </select>
          </div>
          <div className="flex items-center gap-2">
            <input
              type="checkbox"
              id="compact-mode"
              checked={config.compactMode}
              onChange={(e) => updateChatSetting('CompactMode', e.target.checked)}
              className="w-4 h-4 accent-[#22D3EE]"
            />
            <label htmlFor="compact-mode" className="text-xs text-[#CBD5E1]">Compact Mode (smaller gaps)</label>
          </div>
        </div>
      </details>

      {/* Behavior Section */}
      <details className="group space-y-3 rounded-xl border border-[#23263A] bg-[#11131E] p-4 open">
        <summary className="flex items-center justify-between cursor-pointer font-bold text-white">
          <span>Behavior</span>
          <span className="text-[#8B5CF6]">▼</span>
        </summary>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Message Lifetime</label>
            <input
              type="range"
              min={5}
              max={60}
              step={1}
              value={config.messageLifetime}
              onChange={(e) => updateChatSetting('MessageLifetime', Number(e.target.value))}
              className="w-full accent-[#F59E0B]"
            />
            <span className="text-[10px] text-[#64748B]">{config.messageLifetime}s</span>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Max Messages</label>
            <input
              type="range"
              min={5}
              max={100}
              step={5}
              value={config.maxMessages}
              onChange={(e) => updateChatSetting('MaxMessages', Number(e.target.value))}
              className="w-full accent-[#F59E0B]"
            />
            <span className="text-[10px] text-[#64748B]">{config.maxMessages}</span>
          </div>
          <div className="flex items-center gap-2">
            <input
              type="checkbox"
              id="show-timestamps"
              checked={config.showTimestamps}
              onChange={(e) => updateChatSetting('ShowTimestamps', e.target.checked)}
              className="w-4 h-4 accent-[#22D3EE]"
            />
            <label htmlFor="show-timestamps" className="text-xs text-[#CBD5E1]">Show Timestamps</label>
          </div>
          <div className="flex items-center gap-2">
            <input
              type="checkbox"
              id="show-platform-icons"
              checked={config.showPlatformIcons}
              onChange={(e) => updateChatSetting('ShowPlatformIcons', e.target.checked)}
              className="w-4 h-4 accent-[#22D3EE]"
            />
            <label htmlFor="show-platform-icons" className="text-xs text-[#CBD5E1]">Show Platform Icons</label>
          </div>
          <div className="flex items-center gap-2">
            <input
              type="checkbox"
              id="slow-mode"
              checked={config.slowMode}
              onChange={(e) => updateChatSetting('SlowMode', e.target.checked)}
              className="w-4 h-4 accent-[#EC4899]"
            />
            <label htmlFor="slow-mode" className="text-xs text-[#CBD5E1]">Slow Mode</label>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-[#64748B]">Slow Mode Delay</label>
            <input
              type="range"
              min={1}
              max={30}
              step={1}
              value={config.slowModeDelay}
              onChange={(e) => updateChatSetting('SlowModeDelay', Number(e.target.value))}
              className="w-full accent-[#EC4899]"
              disabled={!config.slowMode}
            />
            <span className="text-[10px] text-[#64748B]">{config.slowModeDelay}s</span>
          </div>
        </div>
      </details>

      {/* Badge Colors Section */}
      <details className="group space-y-3 rounded-xl border border-[#23263A] bg-[#11131E] p-4">
        <summary className="flex items-center justify-between cursor-pointer font-bold text-white">
          <span>Badge Colors</span>
          <span className="text-[#8B5CF6]">▼</span>
        </summary>
        <div className="grid grid-cols-2 gap-3">
          {BADGE_TYPES.map((badge) => (
            <div key={badge.value} className="flex items-center gap-2">
              <input
                type="color"
                value={config.badgeColors[badge.value]}
                onChange={(e) => updateChatSetting('BadgeColors', { ...config.badgeColors, [badge.value]: e.target.value })}
                className="w-10 h-10 rounded border border-[#2B354B] cursor-pointer"
              />
              <label className="text-xs text-[#CBD5E1] flex-1">{badge.label}</label>
            </div>
          ))}
        </div>
      </details>

      {/* Live Preview */}
      <div className="rounded-xl border border-[#23263A] bg-[#0B0D16] p-4">
        <div className="font-bold text-white mb-2">Live Preview</div>
        <div
          style={{
            fontFamily: config.fontFamily,
            fontSize: config.fontSize,
            color: config.fontColor,
            backgroundColor: config.backgroundColor,
            border: `${config.borderWidth}px solid ${config.borderColor}`,
            borderRadius: config.borderRadius,
            padding: config.compactMode ? '4px 8px' : '8px 12px',
            maxWidth: '100%',
            overflow: 'hidden',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '4px' }}>
            <span style={{ color: config.badgeColors.moderator, fontWeight: 700, fontSize: '0.8em' }}>[MOD]</span>
            <span style={{ color: config.badgeColors.subscriber, fontWeight: 600, fontSize: '0.85em' }}>[SUB]</span>
            <span style={{ color: config.fontColor, fontWeight: 500 }}>PixelMaster</span>
            {config.showTimestamps && <span style={{ color: '#64748B', fontSize: '0.75em' }}>14:32</span>}
          </div>
          <div style={{ color: config.fontColor, lineHeight: 1.4 }}>
            This is a preview of how your chat messages will look with the current settings. Try adjusting the options above!
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '4px' }}>
            <span style={{ color: config.badgeColors.vip, fontWeight: 700, fontSize: '0.8em' }}>[VIP]</span>
            <span style={{ color: config.fontColor, fontWeight: 500 }}>SpeedRunnerX</span>
            {config.showPlatformIcons && <span style={{ color: '#FF0000' }}>▶</span>}
            {config.showTimestamps && <span style={{ color: '#64748B', fontSize: '0.75em' }}>14:33</span>}
          </div>
          <div style={{ color: config.fontColor, lineHeight: 1.4, marginTop: '4px' }}>
            Great stream! That jump was insane 🔥
          </div>
        </div>
      </div>
    </div>
  );
}

// ============================================
// ALERT EDIT MODAL / SIDE PANEL
// ============================================

interface AlertEditModalProps {
  alert: AlertConfig;
  accent: string;
  isNew?: boolean;
  onSave: (patch: Partial<AlertConfig>) => void;
  onCancel: () => void;
  onTest?: () => void;
  onFormChange?: (patch: Partial<AlertConfig>) => void;
}

function AlertEditModal({
  alert,
  accent,
  isNew = false,
  onSave,
  onCancel,
  onTest,
  onFormChange,
}: AlertEditModalProps) {
  const [formData, setFormData] = useState<Partial<AlertConfig>>({
    label: alert.label,
    enabled: alert.enabled,
    imageUrl: alert.imageUrl,
    imageFileName: alert.imageFileName,
    soundUrl: alert.soundUrl,
    soundFileName: alert.soundFileName,
    animation: alert.animation,
    durationMs: alert.durationMs,
    holdTimeMs: alert.holdTimeMs,
    fontFamily: alert.fontFamily,
    fontSize: alert.fontSize,
    fontColor: alert.fontColor,
    position: alert.position,
    template: alert.template,
    filterMinAmount: alert.filterMinAmount,
    filterSubTier: alert.filterSubTier,
  });

  useEffect(() => {
    if (onFormChange) onFormChange(formData);
  }, [formData, onFormChange]);

  const updateField = <K extends keyof AlertConfig>(key: K, value: AlertConfig[K]) => {
    setFormData((prev) => ({ ...prev, [key]: value }));
  };

  const handleFileUpload = (type: 'image' | 'sound', e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const objectUrl = URL.createObjectURL(file);
    if (type === 'image') {
      updateField('imageUrl', objectUrl);
      updateField('imageFileName', file.name);
    } else {
      updateField('soundUrl', objectUrl);
      updateField('soundFileName', file.name);
    }
  };

  return (
    <PremiumCard variant="elevated" padding="lg" className="space-y-4 animate-slide-in" style={{ borderColor: `${accent}60` }}>
      <div className="flex items-center justify-between">
        <h3 className="font-bold text-white flex items-center gap-2">
          <span className="font-mono text-[11px] px-2 py-0.5 rounded" style={{ backgroundColor: `${accent}30`, color: accent }}>
            {alert.type}
          </span>
          {isNew ? 'New Custom Alert' : `Edit "${alert.label}"`}
        </h3>
        <button onClick={onCancel} className="text-[#94A3B8] hover:text-white">✕</button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        {/* Basic Settings */}
        <div className="space-y-3 sm:col-span-2">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>1</span>
            Basic Settings
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <PremiumInput
              label="Alert Label"
              value={formData.label ?? ''}
              onChange={(e) => updateField('label', e.target.value)}
              placeholder="e.g., Super Chat Alert"
            />
            <div className="sm:col-span-2">
              <PremiumInput
                label="Template (Variables: {{name}}, {{amount}}, {{tier}}, {{message}})"
                value={formData.template ?? ''}
                onChange={(e) => updateField('template', e.target.value)}
                placeholder="e.g., {{name}} just donated {{amount}}! {{message}}"
              />
            </div>
          </div>
        </div>

        {/* Animation & Timing */}
        <div className="space-y-3">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>2</span>
            Animation &amp; Timing
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Animation</label>
              <select
                value={formData.animation ?? 'POP'}
                onChange={(e) => updateField('animation', e.target.value as AlertAnimationType)}
                className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
              >
                {ANIMATION_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>{opt.label}</option>
                ))}
              </select>
            </div>
            <div>
              <PremiumSlider
                label="Duration (ms)"
                value={formData.durationMs ?? 600}
                min={200}
                max={2000}
                step={50}
                valueLabel={formData.durationMs != null ? String(formData.durationMs) : ''}
                onChange={(v) => updateField('durationMs', v)}
              />
            </div>
            <div>
              <PremiumSlider
                label="Hold Time (ms)"
                value={formData.holdTimeMs ?? 3500}
                min={1000}
                max={10000}
                step={500}
                valueLabel={formData.holdTimeMs != null ? String(formData.holdTimeMs) : ''}
                onChange={(v) => updateField('holdTimeMs', v)}
              />
            </div>
          </div>
        </div>

        {/* Typography */}
        <div className="space-y-3">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>3</span>
            Typography
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Font Family</label>
              <select
                value={formData.fontFamily ?? 'Inter, system-ui, sans-serif'}
                onChange={(e) => updateField('fontFamily', e.target.value)}
                className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
              >
                {FONT_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>{opt.label}</option>
                ))}
              </select>
            </div>
            <div>
              <PremiumSlider
                label="Font Size"
                value={formData.fontSize ?? 28}
                min={14}
                max={48}
                step={2}
                valueLabel={formData.fontSize != null ? String(formData.fontSize) : ''}
                unit="px"
                onChange={(v) => updateField('fontSize', v)}
              />
            </div>
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Font Color</label>
              <input
                type="color"
                value={formData.fontColor ?? '#FFFFFF'}
                onChange={(e) => updateField('fontColor', e.target.value)}
                className="w-full h-10 rounded-lg border border-[#262A40] bg-[#0B0D16] cursor-pointer"
              />
            </div>
          </div>
        </div>

        {/* Position */}
        <div className="space-y-3 sm:col-span-2">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>4</span>
            Screen Position
          </h4>
          <div className="grid grid-cols-3 gap-2">
            {POSITION_GRID.map((pos) => (
              <button
                key={pos.id}
                type="button"
                onClick={() => updateField('position', pos.id)}
                className={`min-h-[40px] rounded-lg border px-2 py-1.5 text-[11px] font-bold cursor-pointer ${
                  formData.position === pos.id
                    ? `bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white border-transparent`
                    : 'border-[#24283D] bg-[#0B0D16] text-[#94A3B8] hover:text-white'
                }`}
              >
                {pos.label}
              </button>
            ))}
          </div>
        </div>

        {/* Media Assets */}
        <div className="space-y-3 sm:col-span-2">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>5</span>
            Media Assets (GIF/WebP images, MP3/OGG audio)
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Alert Image (GIF/WebP)</label>
              <input
                type="file"
                accept="image/gif,image/webp,image/png"
                onChange={(e) => handleFileUpload('image', e)}
                className="w-full text-[11px] text-[#94A3B8] file:mr-3 file:rounded-lg file:border file:border-[#262A40] file:bg-[#0B0D16] file:px-3 file:py-1.5 file:text-[11px] file:font-bold cursor-pointer"
              />
              {formData.imageFileName && (
                <p className="mt-1 text-[10px] text-[#22D3EE] font-mono">{formData.imageFileName}</p>
              )}
            </div>
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Alert Sound (MP3/OGG)</label>
              <input
                type="file"
                accept="audio/mpeg,audio/ogg,audio/wav"
                onChange={(e) => handleFileUpload('sound', e)}
                className="w-full text-[11px] text-[#94A3B8] file:mr-3 file:rounded-lg file:border file:border-[#262A40] file:bg-[#0B0D16] file:px-3 file:py-1.5 file:text-[11px] file:font-bold cursor-pointer"
              />
              {formData.soundFileName && (
                <p className="mt-1 text-[10px] text-[#22D3EE] font-mono">{formData.soundFileName}</p>
              )}
            </div>
          </div>
        </div>

        {/* Filters */}
        <div className="space-y-3 sm:col-span-2">
          <h4 className="font-semibold text-white flex items-center gap-2">
            <span className="w-6 h-6 rounded flex items-center justify-center text-[10px]" style={{ backgroundColor: `${accent}30`, color: accent }}>6</span>
            Filters
          </h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <PremiumInput
              label="Minimum Amount"
              type="number"
              value={formData.filterMinAmount ?? ''}
              onChange={(e) => updateField('filterMinAmount', e.target.value ? Number(e.target.value) : undefined)}
              placeholder="e.g., 100 (for bits) or 5 (for dollars)"
            />
            <div>
              <label className="block text-[11px] text-[#94A3B8] mb-1">Sub Tier Filter</label>
              <select
                value={formData.filterSubTier ?? ''}
                onChange={(e) => updateField('filterSubTier', (e.target.value as '1' | '2' | '3' | 'prime' | undefined) || undefined)}
                className="w-full rounded-lg border border-[#262A40] bg-[#0B0D16] px-2.5 py-2 text-white focus:border-[#22D3EE] focus:outline-none"
              >
                <option value="">All Tiers</option>
                <option value="1">Tier 1</option>
                <option value="2">Tier 2</option>
                <option value="3">Tier 3</option>
                <option value="prime">Prime</option>
              </select>
            </div>
          </div>
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-end gap-2 border-t border-[#1E2235] pt-3">
        {onTest && (
          <PremiumButton
            variant="secondary"
            size="sm"
            onClick={onTest}
            iconLeft={<Play className="h-3.5 w-3.5" />}
            style={{ color: accent, borderColor: `${accent}60` }}
          >
            Test Alert
          </PremiumButton>
        )}
        <PremiumButton variant="ghost" size="sm" onClick={onCancel}>
          Cancel
        </PremiumButton>
        <PremiumButton
          variant="primary"
          size="sm"
          onClick={() => onSave(formData)}
          style={{ background: `linear-gradient(135deg, ${accent}, ${accent}CC)` }}
        >
          {isNew ? 'Create Alert' : 'Save Changes'}
        </PremiumButton>
      </div>
    </PremiumCard>
  );
}
