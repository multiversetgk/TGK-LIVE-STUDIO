import React from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  EyeOff,
  Globe,
  Images,
  Lock,
  MessageSquare,
  Mic,
  Music,
  PlaySquare,
  Radio,
  RadioIcon,
  RotateCcw,
  RotateCw,
  ShieldAlert,
} from 'lucide-react';
import { OverlayLayer, OverlayTransition } from '../../studio/studioEngine';
import { generateQrMatrix, resolveLayerSourceType } from '../../studio/creatorStudio';
import {
  FloatingWidgetSize,
  snapCoordinatePercent,
} from '../../studio/overlayScreenSettings';

export interface FloatingHudPreviewConfig {
  enabled: boolean;
  size: FloatingWidgetSize;
  opacity: number;
  showChat: boolean;
  autoDim: boolean;
}

export interface PrivacyShieldPreviewConfig {
  active: boolean;
  message: string;
}

interface OverlayCanvasRendererProps {
  overlays: OverlayLayer[];
  selectedLayerId?: string | null;
  onSelectLayer?: (id: string) => void;
  onDragMoveLayer?: (id: string, xPercent: number, yPercent: number) => void;
  onResizeLayer?: (id: string, widthPercent: number, heightPercent: number) => void;
  onRotateLayer?: (id: string, rotationDeg: number) => void;
  onMoveLayer?: (id: string, direction: 'UP' | 'DOWN') => void;
  onToggleVisibility?: (id: string, visible: boolean) => void;
  onToggleLock?: (id: string, locked: boolean) => void;
  onDuplicateLayer?: (id: string) => void;
  onDeleteLayer?: (id: string) => void;
  showLayerStack?: boolean;
  showSafeGuides?: boolean;
  safeMarginPercent?: number;
  snapToGrid?: boolean;
  gridStepPercent?: number;
  touchLockActive?: boolean;
  floatingHud?: FloatingHudPreviewConfig;
  privacyShield?: PrivacyShieldPreviewConfig;
  animationEpoch?: number;
  compact?: boolean;
  previewOrientation?: 'LANDSCAPE_16_9' | 'PORTRAIT_9_16';
}

function transitionMotionProps(transition: OverlayTransition, exitType?: OverlayLayer['exitTransition']) {
  const exit =
    exitType === 'SLIDE_RIGHT'
      ? { opacity: 0, x: 16, transition: { duration: 0.08 } }
      : exitType === 'SLIDE_DOWN'
        ? { opacity: 0, y: 12, transition: { duration: 0.08 } }
        : exitType === 'ZOOM_OUT'
          ? { opacity: 0, scale: 0.9, transition: { duration: 0.08 } }
          : { opacity: 0, transition: { duration: 0.06 } };

  switch (transition) {
    case 'FADE':
      return {
        initial: { opacity: 0 },
        animate: { opacity: 1 },
        exit,
        transition: { duration: 0.22, ease: 'easeOut' as const },
      };
    case 'SLIDE_LEFT':
      return {
        initial: { opacity: 0, x: -20 },
        animate: { opacity: 1, x: 0 },
        exit,
        transition: { duration: 0.24, ease: 'easeOut' as const },
      };
    case 'SLIDE_UP':
      return {
        initial: { opacity: 0, y: 16 },
        animate: { opacity: 1, y: 0 },
        exit,
        transition: { duration: 0.22, ease: 'easeOut' as const },
      };
    case 'SCALE_POP':
      return {
        initial: { opacity: 0, scale: 0.86 },
        animate: { opacity: 1, scale: 1 },
        exit,
        transition: { duration: 0.2, ease: 'easeOut' as const },
      };
    case 'NONE':
    default:
      return {
        initial: { opacity: 1 },
        animate: { opacity: 1 },
        exit,
        transition: { duration: 0.04 },
      };
  }
}

export const OverlayCanvasRenderer: React.FC<OverlayCanvasRendererProps> = ({
  overlays,
  selectedLayerId = null,
  onSelectLayer,
  onDragMoveLayer,
  onResizeLayer,
  onRotateLayer,
  showSafeGuides = false,
  safeMarginPercent = 6,
  snapToGrid = false,
  gridStepPercent = 5,
  touchLockActive = false,
  floatingHud,
  privacyShield,
  animationEpoch = 0,
  compact = false,
  previewOrientation = 'LANDSCAPE_16_9',
}) => {
  const dragRef = React.useRef<{
    mode: 'MOVE' | 'RESIZE' | 'ROTATE';
    layerId: string;
    startClientX: number;
    startClientY: number;
    startXPercent: number;
    startYPercent: number;
    startWidthPercent: number;
    startHeightPercent: number;
    startRotationDeg: number;
    stageWidth: number;
    stageHeight: number;
    stageCenterX: number;
    stageCenterY: number;
  } | null>(null);
  const [draggingId, setDraggingId] = React.useState<string | null>(null);
  const [snapCenterX, setSnapCenterX] = React.useState<boolean>(false);
  const [snapCenterY, setSnapCenterY] = React.useState<boolean>(false);
  const [rotatingId, setRotatingId] = React.useState<string | null>(null);

  const ordered = [...overlays]
    .filter((l) => l.visible)
    .sort((a, b) => a.zIndex - b.zIndex);

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>, layer: OverlayLayer) => {
    if (!onSelectLayer && !onDragMoveLayer) return;
    e.stopPropagation();
    onSelectLayer?.(layer.id);
    if (!onDragMoveLayer || layer.locked || touchLockActive) return;

    const stageEl = e.currentTarget.parentElement;
    if (!stageEl) return;
    const rect = stageEl.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = {
      mode: 'MOVE',
      layerId: layer.id,
      startClientX: e.clientX,
      startClientY: e.clientY,
      startXPercent: layer.xPercent,
      startYPercent: layer.yPercent,
      startWidthPercent: layer.widthPercent ?? 34,
      startHeightPercent: layer.heightPercent ?? 16,
      startRotationDeg: layer.rotationDeg ?? 0,
      stageWidth: rect.width,
      stageHeight: rect.height,
      stageCenterX: rect.left + rect.width / 2,
      stageCenterY: rect.top + rect.height / 2,
    };
    setDraggingId(layer.id);
  };

  const handleResizePointerDown = (e: React.PointerEvent<HTMLButtonElement>, layer: OverlayLayer) => {
    if (!onResizeLayer || layer.locked || touchLockActive) return;
    e.stopPropagation();
    const layerWrapper = e.currentTarget.closest('[data-overlay-layer="true"]') as HTMLElement | null;
    const stageEl = layerWrapper?.parentElement;
    if (!stageEl) return;
    const rect = stageEl.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = {
      mode: 'RESIZE',
      layerId: layer.id,
      startClientX: e.clientX,
      startClientY: e.clientY,
      startXPercent: layer.xPercent,
      startYPercent: layer.yPercent,
      startWidthPercent: layer.widthPercent ?? 34,
      startHeightPercent: layer.heightPercent ?? 16,
      startRotationDeg: layer.rotationDeg ?? 0,
      stageWidth: rect.width,
      stageHeight: rect.height,
      stageCenterX: rect.left + rect.width / 2,
      stageCenterY: rect.top + rect.height / 2,
    };
    setDraggingId(layer.id);
  };

  const handleRotatePointerDown = (e: React.PointerEvent<HTMLButtonElement>, layer: OverlayLayer) => {
    if (!onRotateLayer || layer.locked || touchLockActive) return;
    e.stopPropagation();
    const layerWrapper = e.currentTarget.closest('[data-overlay-layer="true"]') as HTMLElement | null;
    const stageEl = layerWrapper?.parentElement;
    if (!stageEl) return;
    const rect = stageEl.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = {
      mode: 'ROTATE',
      layerId: layer.id,
      startClientX: e.clientX,
      startClientY: e.clientY,
      startXPercent: layer.xPercent,
      startYPercent: layer.yPercent,
      startWidthPercent: layer.widthPercent ?? 34,
      startHeightPercent: layer.heightPercent ?? 16,
      startRotationDeg: layer.rotationDeg ?? 0,
      stageWidth: rect.width,
      stageHeight: rect.height,
      stageCenterX: rect.left + rect.width / 2,
      stageCenterY: rect.top + rect.height / 2,
    };
    setRotatingId(layer.id);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLElement>, layer: OverlayLayer) => {
    const drag = dragRef.current;
    if (!drag || drag.layerId !== layer.id || layer.locked || touchLockActive) return;

    const dxPercent = ((e.clientX - drag.startClientX) / drag.stageWidth) * 100;
    const dyPercent = ((e.clientY - drag.startClientY) / drag.stageHeight) * 100;

    if (drag.mode === 'MOVE' && onDragMoveLayer) {
      const nextX = snapCoordinatePercent(drag.startXPercent + dxPercent, {
        snapEnabled: snapToGrid,
        stepPercent: gridStepPercent,
        maxPercent: 92,
      });
      const nextY = snapCoordinatePercent(drag.startYPercent + dyPercent, {
        snapEnabled: snapToGrid,
        stepPercent: gridStepPercent,
        maxPercent: 92,
      });
      const centerX = nextX + (layer.widthPercent ?? 34) / 2;
      const centerY = nextY + (layer.heightPercent ?? 16) / 2;
      setSnapCenterX(Math.abs(centerX - 50) <= 3);
      setSnapCenterY(Math.abs(centerY - 50) <= 3);
      onDragMoveLayer(layer.id, nextX, nextY);
    } else if (drag.mode === 'RESIZE' && onResizeLayer) {
      const nextW = Math.max(12, Math.min(100, Math.round(drag.startWidthPercent + dxPercent)));
      const nextH = Math.max(8, Math.min(100, Math.round(drag.startHeightPercent + dyPercent)));
      onResizeLayer(layer.id, nextW, nextH);
    } else if (drag.mode === 'ROTATE' && onRotateLayer) {
      const centerX = drag.stageCenterX;
      const centerY = drag.stageCenterY;
      const angle = Math.atan2(e.clientY - centerY, e.clientX - centerX) * (180 / Math.PI);
      const snappedAngle = snapToGrid ? Math.round(angle / 15) * 15 : angle;
      onRotateLayer(layer.id, snappedAngle);
    }
  };

  const handlePointerUp = (e: React.PointerEvent<HTMLElement>) => {
    if (!dragRef.current) return;
    try {
      e.currentTarget.releasePointerCapture(e.pointerId);
    } catch {
      /* ignore if capture already released */
    }
    dragRef.current = null;
    setDraggingId(null);
    setRotatingId(null);
    setSnapCenterX(false);
    setSnapCenterY(false);
  };

  const hudScaleClass =
    floatingHud?.size === 'COMPACT'
      ? 'scale-90'
      : floatingHud?.size === 'LARGE'
        ? 'scale-105'
        : 'scale-100';

  const isPortrait = previewOrientation === 'PORTRAIT_9_16';

  // All layers sorted by zIndex (bottom to top)
  const allLayers = [...overlays].sort((a, b) => a.zIndex - b.zIndex);

  const LayerStackPanel = () => (
    <div className="absolute left-0 top-0 bottom-0 w-48 bg-[#08090F]/95 border-r border-[#1E2136] flex flex-col z-20">
      <div className="flex items-center justify-between p-2 border-b border-[#1E2136]">
        <span className="text-xs font-bold text-[#CCFF00] flex items-center gap-1">
          <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M3 3h18v18H3z"/><path d="M3 9h18"/></svg>
          Layers
        </span>
        <span className="text-[10px] text-[#64748B] font-mono">{overlays.length}</span>
      </div>
      <div className="flex-1 overflow-y-auto p-1 space-y-1">
        {allLayers.slice().reverse().map((layer, index) => {
          const isSelected = selectedLayerId === layer.id;
          const sourceType = resolveLayerSourceType(layer);
          const zIndex = layer.zIndex;
          return (
            <div
              key={layer.id}
              onClick={() => onSelectLayer?.(layer.id)}
              onMouseDown={(e) => {
                e.stopPropagation();
                onSelectLayer?.(layer.id);
              }}
              className={`group relative flex items-center gap-2 p-2 rounded-lg transition-colors cursor-pointer ${
                layer.visible
                  ? isSelected
                    ? 'bg-[#102030] border border-[#22D3EE]'
                    : 'bg-[#0B0D16] hover:bg-[#161329]'
                  : 'bg-[#0B0D16] opacity-50 hover:bg-[#161329]'
              } border`}
              style={{ borderColor: layer.visible ? (isSelected ? '#22D3EE' : '#262A40') : '#262A40' }}
            >
              {/* Drag handle for reordering */}
              <div
                className="absolute left-1 top-1/2 -translate-y-1/2 w-5 h-5 cursor-grab opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center text-[#64748B]"
                onMouseDown={(e) => {
                  e.stopPropagation();
                  e.preventDefault();
                }}
              >
                <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M3 12h18M3 6h18M3 18h18"/></svg>
              </div>

              {/* Visibility toggle */}
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  onToggleVisibility?.(layer.id, !layer.visible);
                }}
                className={`relative flex-shrink-0 w-6 h-6 rounded flex items-center justify-center transition-colors ${
                  layer.visible
                    ? 'bg-[#10B981]/20 text-[#34D399] border border-[#10B981]/40'
                    : 'bg-[#171A29] text-[#64748B] border border-[#262A40]'
                }`}
                aria-label={layer.visible ? 'Hide layer' : 'Show layer'}
              >
                {layer.visible ? (
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
                ) : (
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-4.47 0-8.26-3.62-9.94-8.06"/><path d="M9.9 4.24A9.12 9.12 0 0 0 12 4c4.47 0 8.26 3.62 9.94 8.06"/></svg>
                )}
              </button>

              {/* Layer thumbnail/icon */}
              <div className="relative flex-shrink-0 w-8 h-8 rounded border border-[#262A40] bg-[#08090F] flex items-center justify-center overflow-hidden">
                {layer.locked && (
                  <span className="absolute top-0 right-0 w-5 h-5 bg-[#8B5CF6]/20 text-[#A855F7] flex items-center justify-center text-[9px]">
                    <svg className="h-3 w-3" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="6" width="16" height="12" rx="2"/><path d="M10 6V4a2 2 0 0 1 4 0v2"/></svg>
                  </span>
                )}
                {sourceType === 'GIF' ? (
                  <svg className="h-4 w-4 text-[#EC4899]" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="2" width="20" height="20" rx="2"/><path d="M8 14a2 2 0 0 0 0 4h8a2 2 0 0 0 0-4"/><path d="M10 10h4"/></svg>
                ) : sourceType === 'VIDEO_PLAYLIST' || sourceType === 'LOCAL_VIDEO' ? (
                  <svg className="h-4 w-4 text-[#22D3EE]" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polygon points="23 7 16 12 23 17 23 7"/><rect x="1" y="5" width="15" height="14" rx="2" ry="2"/></svg>
                ) : sourceType === 'IMAGE_PLAYLIST' ? (
                  <svg className="h-4 w-4 text-[#A855F7]" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="2" width="20" height="20" rx="2"/><path d="M16 2v20"/><path d="M8 14l4-4 4 4 4-4 4 4"/></svg>
                ) : layer.kind === 'TICKER' ? (
                  <svg className="h-4 w-4 text-[#F59E0B]" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M4 12h16"/><path d="M12 8l4 4-4 4"/></svg>
                ) : layer.kind === 'WATERMARK' || layer.animatedTextStyle === 'CHANNEL_BRANDING' ? (
                  <svg className="h-4 w-4 text-[#22D3EE]" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="10"/><path d="M12 6v6l4 2"/></svg>
                ) : (
                  <span className="text-[9px] font-bold text-[#22D3EE] font-mono">{layer.title.slice(0, 2).toUpperCase()}</span>
                )}
              </div>

              {/* Layer info */}
              <div className="flex-1 min-w-0 ml-2">
                <div className="flex items-center gap-1 truncate">
                  <span className="text-xs font-bold text-white truncate">{layer.title}</span>
                  <span className="font-mono text-[9px] text-[#C084FC]">L{zIndex + 1}</span>
                </div>
                <div className="text-[10px] text-[#64748B] truncate">{sourceType}</div>
              </div>

              {/* Actions */}
              <div className="flex items-center gap-1 opacity-0 group-hover:opacity-100 transition-opacity">
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    onToggleLock?.(layer.id, !layer.locked);
                  }}
                  className={`p-1.5 rounded transition-colors ${
                    layer.locked
                      ? 'bg-[#8B5CF6]/20 text-[#E9D5FF] border border-[#8B5CF6]/40'
                      : 'bg-[#1E2238] text-[#64748B] border border-[#262A40]'
                  }`}
                  aria-label={layer.locked ? 'Unlock' : 'Lock'}
                >
                  {layer.locked ? (
                    <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="6" width="16" height="12" rx="2"/><path d="M10 6V4a2 2 0 0 1 4 0v2"/></svg>
                  ) : (
                    <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="2" y="6" width="16" height="12" rx="2"/><path d="M10 6V4a2 2 0 0 1 4 0v2"/></svg>
                  )}
                </button>
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    onDuplicateLayer?.(layer.id);
                  }}
                  className="p-1.5 rounded bg-[#1E2238] text-[#94A3B8] hover:text-white hover:bg-[#2E3950] transition-colors"
                  aria-label="Duplicate"
                >
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
                </button>
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    onMoveLayer?.(layer.id, 'UP');
                  }}
                  disabled={layer.zIndex === overlays.length - 1}
                  className="p-1.5 rounded bg-[#1E2238] text-[#94A3B8] hover:text-white disabled:opacity-30 disabled:cursor-not-allowed transition-colors"
                  aria-label="Move up"
                >
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M18 15l-6-6-6 6"/></svg>
                </button>
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    onMoveLayer?.(layer.id, 'DOWN');
                  }}
                  disabled={layer.zIndex === 0}
                  className="p-1.5 rounded bg-[#1E2238] text-[#94A3B8] hover:text-white disabled:opacity-30 disabled:cursor-not-allowed transition-colors"
                  aria-label="Move down"
                >
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M6 9l6 6 6-6"/></svg>
                </button>
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    onDeleteLayer?.(layer.id);
                  }}
                  className="p-1.5 rounded bg-[#1E2238] text-[#94A3B8] hover:text-[#FCA5A5] hover:bg-[#3E1E2E] transition-colors"
                  aria-label="Delete"
                >
                  <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/></svg>
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );


  return (
    <>
      {showSafeGuides && (
        <div
          aria-hidden="true"
          data-testid="overlay-safe-guides"
          className="pointer-events-none absolute inset-0 z-5"
        >
          <div
            style={{ inset: `${safeMarginPercent}%` }}
            className="absolute rounded border border-dashed border-[#22D3EE]/40"
          />
          <div className="absolute inset-y-0 left-1/3 w-px bg-[#22D3EE]/15" />
          <div className="absolute inset-y-0 left-2/3 w-px bg-[#22D3EE]/15" />
          <div className="absolute inset-x-0 top-1/3 h-px bg-[#22D3EE]/15" />
          <div className="absolute inset-x-0 top-2/3 h-px bg-[#22D3EE]/15" />
          {snapCenterX && (
            <div className="absolute inset-y-0 left-1/2 w-px bg-[#EC4899]/80 shadow-[0_0_8px_#EC4899]" />
          )}
          {snapCenterY && (
            <div className="absolute inset-x-0 top-1/2 h-px bg-[#EC4899]/80 shadow-[0_0_8px_#EC4899]" />
          )}
        </div>
      )}

      <div className="relative flex h-full w-full">
        {showLayerStack && <LayerStackPanel />}

        <div className={`flex-1 relative ${isPortrait ? 'ml-48' : 'ml-48'} min-w-0`}>
          <AnimatePresence>
            {ordered.map((layer) => {
          const motionCfg = transitionMotionProps(layer.transition, layer.exitTransition);
          const isSelected = selectedLayerId === layer.id;
          const interactive = Boolean(onSelectLayer || onDragMoveLayer);
          const canDrag = Boolean(onDragMoveLayer) && !layer.locked && !touchLockActive;
          const canResize = Boolean(onResizeLayer) && isSelected && !layer.locked && !touchLockActive;
          const canRotate = Boolean(onRotateLayer) && isSelected && !layer.locked && !touchLockActive;
          const isDragging = draggingId === layer.id;
          const isRotating = rotatingId === layer.id;
          const sourceType = resolveLayerSourceType(layer);
          const isTicker =
            layer.kind === 'TICKER' || layer.animatedTextStyle === 'SCROLLING_TICKER';
          const layerRotation = layer.rotationDeg ?? 0;

          return (
            <motion.div
              key={`${layer.id}-${animationEpoch}`}
              data-overlay-layer="true"
              data-testid={`canvas-overlay-${layer.id}`}
              initial={motionCfg.initial}
              animate={motionCfg.animate}
              exit={motionCfg.exit}
              transition={motionCfg.transition}
              onClick={
                interactive
                  ? (e) => {
                      e.stopPropagation();
                      onSelectLayer?.(layer.id);
                    }
                  : undefined
              }
              onPointerDown={interactive ? (e) => handlePointerDown(e, layer) : undefined}
              onPointerMove={canDrag ? (e) => handlePointerMove(e, layer) : undefined}
              onPointerUp={canDrag ? handlePointerUp : undefined}
              onPointerCancel={canDrag ? handlePointerUp : undefined}
              style={{
                position: 'absolute',
                left: isTicker ? '0%' : `${layer.xPercent}%`,
                top: `${layer.yPercent}%`,
                right: isTicker ? '0%' : undefined,
                width: !isTicker && layer.widthPercent ? `${layer.widthPercent}%` : undefined,
                height: !isTicker && layer.heightPercent ? `${layer.heightPercent}%` : undefined,
                zIndex: 10 + layer.zIndex,
                opacity: layer.opacity,
                transformOrigin: 'center center',
              }}
              className={`${
                canDrag
                  ? isDragging
                    ? 'cursor-grabbing touch-none select-none'
                    : 'cursor-grab touch-none select-none'
                  : interactive
                  ? layer.locked || touchLockActive
                    ? 'cursor-not-allowed select-none'
                    : 'cursor-pointer select-none'
                  : 'pointer-events-none'
              } ${isTicker ? 'w-full' : 'max-w-[96%]'}`}
            >
              <div
                style={{
                  transform: `scale(${compact ? layer.scale * 0.78 : layer.scale}) rotate(${layerRotation}deg)`,
                  transformOrigin: 'center center',
                }}
                className={`relative h-full w-full flex items-stretch ${
                  isSelected
                    ? 'rounded-lg ring-2 ring-[#22D3EE] ring-offset-1 ring-offset-[#08090F]'
                    : ''
                } ${layer.loopAnimation === 'PULSE_GLOW' ? 'animate-pulse' : ''}`}
              >
                {isSelected && layer.locked && (
                  <span className="absolute -top-2.5 -right-2.5 z-20 flex h-5 w-5 items-center justify-center rounded-full bg-[#8B5CF6] text-white shadow">
                    <Lock className="h-3 w-3" />
                  </span>
                )}

                {/* ROTATION HANDLE - Top center */}
                {canRotate && !isTicker && (
                  <button
                    type="button"
                    aria-label={`Rotate ${layer.title}`}
                    data-testid={`rotate-handle-${layer.id}`}
                    onPointerDown={(e) => handleRotatePointerDown(e, layer)}
                    onPointerMove={(e) => handlePointerMove(e, layer)}
                    onPointerUp={handlePointerUp}
                    onPointerCancel={handlePointerUp}
                    onClick={(e) => e.stopPropagation()}
                    className="absolute top-[-18px] left-1/2 -translate-x-1/2 z-30 flex h-7 w-7 items-center justify-center rounded-full border-2 border-[#08090F] bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white shadow-lg cursor-grab touch-none"
                    title="Drag to rotate overlay"
                  >
                    <svg className="h-3.5 w-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M23 4v6h-6" /><path d="M1 20v-6h6" /><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15" /></svg>
                  </button>
                )}

                {/* RESIZE HANDLE - Bottom right */}
                {canResize && !isTicker && (
                  <button
                    type="button"
                    aria-label={`Resize ${layer.title}`}
                    data-testid={`resize-handle-${layer.id}`}
                    onPointerDown={(e) => handleResizePointerDown(e, layer)}
                    onPointerMove={(e) => handlePointerMove(e, layer)}
                    onPointerUp={handlePointerUp}
                    onPointerCancel={handlePointerUp}
                    onClick={(e) => e.stopPropagation()}
                    className="absolute bottom-[-10px] right-[-10px] z-30 flex h-8 w-8 items-center justify-center rounded-full border-2 border-[#08090F] bg-gradient-to-r from-[#EC4899] to-[#F97316] text-white shadow-lg cursor-nwse-resize touch-none"
                    title="Drag to resize overlay"
                  >
                    <span className="h-2 w-2 rounded-full bg-white" />
                  </button>
                )}

                {/* QUICK ACTIONS - Top right when selected */}
                {isSelected && !isTicker && !layer.locked && (
                  <div className="absolute top-[-10px] right-[-10px] z-20 flex items-center gap-1">
                    {canRotate && (
                      <button
                        type="button"
                        onClick={() => onRotateLayer?.(layer.id, ((layer.rotationDeg ?? 0) + 90) % 360)}
                        className="flex h-6 w-6 items-center justify-center rounded-full bg-[#8B5CF6]/20 text-[#A855F7] hover:bg-[#8B5CF6]/40 hover:text-white transition-colors"
                        title="Rotate 90°"
                      >
                        <RotateCw className="h-3.5 w-3.5" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => onRotateLayer?.(layer.id, 0)}
                      className="flex h-6 w-6 items-center justify-center rounded-full bg-[#8B5CF6]/20 text-[#A855F7] hover:bg-[#8B5CF6]/40 hover:text-white transition-colors"
                      title="Reset rotation"
                    >
                      <RotateCcw className="h-3.5 w-3.5" />
                    </button>
                  </div>
                )}

                {isSelected && layer.locked && (
                  <span className="absolute -top-2.5 -right-2.5 z-20 flex h-5 w-5 items-center justify-center rounded-full bg-[#8B5CF6] text-white shadow">
                    <Lock className="h-3 w-3" />
                  </span>
                )}

                {canResize && !isTicker && (
                  <button
                    type="button"
                    aria-label={`Resize ${layer.title}`}
                    data-testid={`resize-handle-${layer.id}`}
                    onPointerDown={(e) => handleResizePointerDown(e, layer)}
                    onPointerMove={(e) => handlePointerMove(e, layer)}
                    onPointerUp={handlePointerUp}
                    onPointerCancel={handlePointerUp}
                    onClick={(e) => e.stopPropagation()}
                    className="absolute bottom-[-10px] right-[-10px] z-30 flex h-8 w-8 items-center justify-center rounded-full border-2 border-[#08090F] bg-gradient-to-r from-[#EC4899] to-[#F97316] text-white shadow-lg cursor-nwse-resize touch-none"
                    title="Drag to resize overlay"
                  >
                    <span className="h-2 w-2 rounded-full bg-white" />
                  </button>
                )}

                {sourceType === 'QR_CODE' ? (
                  <QrCodeOverlayCard layer={layer} compact={compact} />
                ) : (sourceType === 'PNG' || sourceType === 'JPEG' || sourceType === 'GIF') &&
                  layer.assetUrl ? (
                  <div className="inline-flex h-full w-full flex-col items-start justify-center rounded-md overflow-hidden border border-[#22D3EE]/30 bg-[#0B0E14]/50">
                    {sourceType === 'GIF' ? (
                      <img
                        src={layer.assetUrl}
                        alt={layer.title}
                        referrerPolicy="no-referrer"
                        className="h-full w-full object-contain select-none animate-none"
                        draggable={false}
                        style={{ imageRendering: 'crisp-edges' }}
                      />
                    ) : (
                      <img
                        src={layer.assetUrl}
                        alt={layer.title}
                        referrerPolicy="no-referrer"
                        className="h-full w-full object-contain select-none"
                        draggable={false}
                      />
                    )}
                  </div>
                ) : sourceType === 'LOCAL_VIDEO' || sourceType === 'VIDEO_PLAYLIST' ? (
                  <div className="flex h-full w-full items-center rounded-lg border border-[#7C3AED]/55 bg-[#0B0D16]/90 p-2 backdrop-blur-sm">
                    {layer.assetUrl && layer.assetUrl.startsWith('blob:') ? (
                      <video
                        src={layer.assetUrl}
                        autoPlay
                        loop
                        muted
                        playsInline
                        className="h-full w-full rounded object-cover"
                      />
                    ) : (
                      <div className="flex items-center gap-2 min-w-0">
                        <PlaySquare className="h-4 w-4 shrink-0 text-[#22D3EE]" />
                        <div className="min-w-0">
                          <div className="truncate font-semibold text-white text-[11px]">
                            {layer.content || layer.title}
                          </div>
                          <div className="font-mono text-[9px] text-[#22D3EE]">
                            {sourceType === 'VIDEO_PLAYLIST'
                              ? `PLAYLIST · ${layer.playlistItems?.length || 2} CLIPS`
                              : 'HARDWARE VIDEO LOOP'}
                          </div>
                        </div>
                      </div>
                    )}
                  </div>
                ) : sourceType === 'IMAGE_PLAYLIST' ? (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#8B5CF6]/55 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                    <div className="flex items-center gap-1.5">
                      <Images className="h-3.5 w-3.5 text-[#C084FC]" />
                      <span className="truncate text-[11px] font-semibold text-white">
                        {layer.content || layer.title}
                      </span>
                    </div>
                    <div className="font-mono text-[9px] text-[#CBD5E1]">
                      SLIDESHOW · {layer.playlistItems?.length || 3} SLIDES
                    </div>
                  </div>
                ) : sourceType === 'AUDIO_ASSET' ? (
                  <div className="flex h-full w-full items-center gap-1.5 rounded-lg border border-[#22D3EE]/40 bg-[#0B0D16]/88 px-2.5 py-1 backdrop-blur-sm">
                    <Music className="h-3.5 w-3.5 shrink-0 text-[#22D3EE]" />
                    <div className="min-w-0">
                      <div className="truncate text-[10px] font-semibold text-white">
                        {layer.content || layer.title}
                      </div>
                      <div className="font-mono text-[8px] text-[#94A3B8]">
                        {layer.licenseId ?? 'CC0-1.0'} · 48kHz BUS
                      </div>
                    </div>
                  </div>
                ) : sourceType === 'WEB_WIDGET' ? (
                  <iframe
                    src={layer.assetUrl || layer.subtext || 'https://tgkstudio.app/widgets/chat'}
                    title={layer.title}
                    className="h-full w-full rounded-lg border border-[#22D3EE]/30 bg-[#0B0D14] overflow-hidden"
                    sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-modals allow-top-navigation-by-user-activation"
                    referrerPolicy="no-referrer"
                    allow="camera; microphone; autoplay; clipboard-write"
                    loading="lazy"
                    style={{ backgroundColor: '#0B0D14' }}
                  />
                ) : sourceType === 'EXTERNAL_RTMP' ? (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#7C3AED]/60 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                    <div className="flex items-center gap-1.5">
                      <RadioIcon className="h-3.5 w-3.5 shrink-0 text-[#EC4899]" />
                      <span className="truncate text-[10px] font-semibold text-white">
                        {layer.content || layer.title}
                      </span>
                    </div>
                    <div className="truncate font-mono text-[9px] text-[#22D3EE]">
                      RTMP INGEST · LIVE FEED
                    </div>
                  </div>
                ) : layer.kind === 'WATERMARK' ||
                  sourceType === 'LOGO' ||
                  layer.animatedTextStyle === 'CHANNEL_BRANDING' ? (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#7C3AED]/55 bg-[#0B0D16]/88 px-2.5 py-1.5 backdrop-blur-sm">
                    <div
                      className={`truncate font-mono font-extrabold tracking-wider text-[#22D3EE] ${
                        compact ? 'text-[9px]' : 'text-[11px]'
                      }`}
                    >
                      {layer.content || 'TGK STUDIO'}
                    </div>
                    {layer.subtext && (
                      <div
                        className={`truncate font-mono text-[#E9D5FF] ${
                          compact ? 'text-[7px]' : 'text-[9px]'
                        }`}
                      >
                        {layer.subtext}
                      </div>
                    )}
                  </div>
                ) : layer.kind === 'TICKER' || layer.animatedTextStyle === 'SCROLLING_TICKER' ? (
                  <div className="flex h-full w-full items-center overflow-hidden border-t border-[#7C3AED]/45 bg-[#090B14]/92 px-3 py-1 font-mono text-[10px] text-[#22D3EE] whitespace-nowrap">
                    <span className="inline-block truncate max-w-full">{layer.content}</span>
                  </div>
                ) : layer.animatedTextStyle === 'LIVE_ANNOUNCEMENT' ? (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#EF4444]/65 bg-[#120B14]/92 px-3 py-1.5 backdrop-blur-sm">
                    <div className="font-mono text-[8px] font-bold uppercase tracking-widest text-[#FCA5A5]">
                      LIVE ANNOUNCEMENT
                    </div>
                    <div
                      className={`truncate font-bold text-white leading-tight ${
                        compact ? 'text-[10px]' : 'text-xs'
                      }`}
                    >
                      {layer.content}
                    </div>
                    {layer.subtext && (
                      <div className="truncate text-[9px] text-[#CBD5E1] mt-0.5">{layer.subtext}</div>
                    )}
                  </div>
                ) : layer.animatedTextStyle === 'SOCIAL_USERNAME' ? (
                  <div className="flex h-full w-full items-center gap-2 rounded-lg border border-[#8B5CF6]/55 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                    <span className="truncate font-mono font-bold text-[#22D3EE] text-[11px]">
                      {layer.content || '@tgkstudio'}
                    </span>
                    {layer.subtext && (
                      <span className="truncate text-[9px] text-[#CBD5E1]">{layer.subtext}</span>
                    )}
                  </div>
                ) : layer.animatedTextStyle === 'LIVE_ANNOUNCEMENT' ? (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#EF4444]/65 bg-[#120B14]/92 px-3 py-1.5 backdrop-blur-sm">
                    <div className="font-mono text-[8px] font-bold uppercase tracking-widest text-[#FCA5A5]">
                      LIVE ANNOUNCEMENT
                    </div>
                    <div
                      className={`truncate font-bold text-white leading-tight ${
                        compact ? 'text-[10px]' : 'text-xs'
                      }`}
                    >
                      {layer.content}
                    </div>
                    {layer.subtext && (
                      <div className="truncate text-[9px] text-[#CBD5E1] mt-0.5">{layer.subtext}</div>
                    )}
                  </div>
                ) : layer.animatedTextStyle === 'SOCIAL_USERNAME' ? (
                  <div className="flex h-full w-full items-center gap-2 rounded-lg border border-[#8B5CF6]/55 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                    <span className="truncate font-mono font-bold text-[#22D3EE] text-[11px]">
                      {layer.content || '@tgkstudio'}
                    </span>
                    {layer.subtext && (
                      <span className="truncate text-[9px] text-[#CBD5E1]">{layer.subtext}</span>
                    )}
                  </div>
                ) : (
                  <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#7C3AED]/55 bg-[#0B0D16]/90 px-3 py-1.5 backdrop-blur-sm">
                    <div
                      className={`truncate font-bold text-white leading-tight ${
                        compact ? 'text-[10px]' : 'text-xs'
                      }`}
                    >
                      {layer.content}
                    </div>
                    {layer.subtext && (
                      <div
                        className={`truncate text-[#22D3EE] leading-tight mt-0.5 ${
                          compact ? 'text-[8px]' : 'text-[10px]'
                        }`}
                      >
                        {layer.subtext}
                      </div>
                    )}
                  </div>
                )}
              </div>
            </motion.div>
          );
        })}
      </AnimatePresence>

      {/* Mobile Floating Control Bubble Preview (Screen Cast Overlay HUD) */}
      {floatingHud?.enabled && (
        <div
          data-testid="stage-floating-hud-preview"
          style={{ opacity: floatingHud.opacity }}
          className={`pointer-events-none absolute right-2.5 top-2.5 z-30 flex flex-col items-end gap-1 origin-top-right ${hudScaleClass}`}
        >
          <div className="inline-flex items-center gap-1.5 rounded-full border border-[#EC4899]/60 bg-[#120F24]/92 px-2.5 py-1 shadow-lg backdrop-blur-md">
            <span className="h-2 w-2 rounded-full bg-[#EF4444]" />
            <span className="font-mono text-[9px] font-extrabold text-white">TGK HUD</span>
            <Mic className="h-3 w-3 text-[#22D3EE]" />
            {floatingHud.showChat && <MessageSquare className="h-3 w-3 text-[#C084FC]" />}
          </div>
          {floatingHud.showChat && !compact && (
            <div className="hidden sm:block max-w-[140px] rounded-xl border border-[#2A2D46] bg-[#090B14]/88 px-2.5 py-1 text-[9px] text-[#CBD5E1] backdrop-blur-md">
              <div className="font-bold text-[#22D3EE]">Chat Bubble</div>
              <div className="truncate text-[#94A3B8]">Viewer: Looking crisp!</div>
            </div>
          )}
        </div>
      )}

      {/* Privacy Shield Curtain Preview */}
      {privacyShield?.active && (
        <div
          data-testid="stage-privacy-shield"
          className="pointer-events-none absolute inset-0 z-40 flex flex-col items-center justify-center bg-[#08090F]/92 p-4 text-center backdrop-blur-md"
        >
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl border border-[#EC4899]/55 bg-[#1B1230] text-[#F472B6]">
            <EyeOff className="h-5 w-5" />
          </div>
          <div className="mt-2.5 text-sm font-extrabold text-white">Privacy Shield Active</div>
          <p className="mt-1 max-w-xs text-xs text-[#CBD5E1]">{privacyShield.message}</p>
          <div className="mt-2 inline-flex items-center gap-1 font-mono text-[10px] text-[#22D3EE]">
            <ShieldAlert className="h-3 w-3" />
            <span>Sensitive screen content hidden from viewers</span>
          </div>
        </div>
      )}

      {/* ORIENTATION INDICATOR */}
      <div className="pointer-events-none absolute bottom-3 left-3 z-20 flex items-center gap-1.5 rounded-xl bg-[#08090F]/80 px-2 py-1 text-[10px] font-bold text-[#94A3B8] backdrop-blur">
        <span>{isPortrait ? '📱 9:16' : '🖥️ 16:9'}</span>
        <span className="text-[#22D3EE]">Prism Live</span>
      </div>

      {/* ROTATION INFO TOAST */}
      {rotatingId && (
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: -20 }}
          className="pointer-events-none absolute top-6 left-1/2 -translate-x-1/2 z-50 flex items-center gap-2 rounded-xl bg-[#08090F]/95 px-4 py-2 text-sm font-bold text-[#CCFF00] border border-[#CCFF00]/30 shadow-[0_0_20px_rgba(204,255,0,0.3)] backdrop-blur"
        >
          <RotateCw className="h-4 w-4 animate-spin text-[#CCFF00]" />
          <span>Rotating...</span>
        </motion.div>
      )}
    </div>
    </div>
    </>
  );
};

const QrCodeOverlayCard: React.FC<{ layer: OverlayLayer; compact: boolean }> = ({
  layer,
  compact,
}) => {
  const matrix = React.useMemo(
    () => generateQrMatrix(layer.qrPayload || layer.content || 'https://tgkstudio.app', 15),
    [layer.qrPayload, layer.content],
  );
  return (
    <div className="inline-flex max-w-full flex-col items-center rounded-lg border border-[#22D3EE]/50 bg-[#0B0D16]/92 p-1 sm:p-1.5 backdrop-blur-sm">
      <div className="w-full max-w-[44px] sm:max-w-[68px] rounded bg-white p-0.5 sm:p-1">
        <svg
          className={`block w-full h-auto ${compact ? 'max-w-[40px]' : 'max-w-[64px]'}`}
          viewBox="0 0 15 15"
          shapeRendering="crispEdges"
          aria-label={`QR Code for ${layer.qrPayload || layer.title}`}
        >
          <rect width="15" height="15" fill="#FFFFFF" />
          {matrix.map((row, y) =>
            row.map((cell, x) =>
              cell ? <rect key={`${x}-${y}`} x={x} y={y} width="1" height="1" fill="#0B0E14" /> : null,
            ),
          )}
        </svg>
      </div>
      <div className="mt-0.5 sm:mt-1 max-w-[54px] sm:max-w-[82px] truncate font-mono text-[7px] sm:text-[8px] font-semibold text-[#22D3EE]">
        {layer.subtext || layer.content || 'SCAN QR'}
      </div>
    </div>
  );
};

export default OverlayCanvasRenderer;