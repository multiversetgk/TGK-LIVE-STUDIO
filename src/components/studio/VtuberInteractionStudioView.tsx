import React, { useEffect, useRef, useState } from 'react';
import {
  FlipHorizontal2,
  Image as ImageIcon,
  Layers,
  MessageSquare,
  Mic,
  Radio,
  RotateCcw,
  Sliders,
  Sparkles,
  Upload,
  Wand2,
  Zap,
} from 'lucide-react';
import defaultAvatarImgUrl from '../../assets/images/vtuber_avatar_tgk_cyber_1796377745548.jpg';
import defaultBackdropImgUrl from '../../assets/images/vtuber_backdrop_studio_1796377747311.jpg';
import { StudioNavId } from '../../studio/studioEngine';
import {
  ANIMATED_REACTIONS,
  ANIMATED_TEXT_TEMPLATES,
  AVATAR_EXPRESSIONS,
  AVATAR_POSITION_PRESETS,
  AnimatedReactionId,
  AvatarExpression,
  BACKGROUND_EFFECTS,
  CAMERA_FILTERS,
  CUSTOM_TGK_EFFECTS,
  CustomTgkEffectId,
  EXPANDABLE_3D_AVATAR_BRIDGE,
  INITIAL_LIVE_EFFECTS,
  LiveEffectsConfig,
  ReactionParticle,
  VtuberAvatarMode,
  VtuberBackgroundMode,
  VtuberStudioConfig,
  clampAvatarTransform,
  createReactionParticles,
  evaluateVoiceResponsiveAvatar,
  resolveCanvasFilterCss,
  validateAvatarUpload,
} from '../../studio/vtuberInteraction';

interface VtuberInteractionStudioViewProps {
  micLevelDb: number;
  onNavigate: (nav: StudioNavId) => void;
  onOpenChatStudio: () => void;
}

const INITIAL_VTUBER_CONFIG: VtuberStudioConfig = {
  enabled: true,
  mode: 'PNG_TUBER_VOICE_REACTIVE',
  activeExpression: 'NEUTRAL',
  staticPngUrl: defaultAvatarImgUrl,
  pngTuber: {
    idleClosedMouthUrl: defaultAvatarImgUrl,
    talkingOpenMouthUrl: null,
    blinkClosedEyesUrl: null,
    talkingBlinkUrl: null,
    voiceActivationThresholdDb: -34,
    bounceAmplitudePx: 14,
    blinkIntervalMs: 3800,
  },
  gifAvatarUrl: null,
  gifMaxFps: 24,
  expressionImageOverrides: {},
  backgroundMode: 'STUDIO_ROOM',
  backgroundColorHex: '#0B0E14',
  customBackgroundUrl: null,
  transform: {
    x: 0.5,
    y: 0.56,
    scale: 1.0,
    rotationDeg: 0,
    flipHorizontal: false,
    opacity: 1.0,
  },
};

export const VtuberInteractionStudioView: React.FC<VtuberInteractionStudioViewProps> = ({
  micLevelDb,
  onNavigate,
  onOpenChatStudio,
}) => {
  const [subPanel, setSubPanel] = useState<'vtuber' | 'effects'>('vtuber');
  const [vtuber, setVtuber] = useState<VtuberStudioConfig>(INITIAL_VTUBER_CONFIG);
  const [effects, setEffects] = useState<LiveEffectsConfig>(INITIAL_LIVE_EFFECTS);
  const [voiceTestEnabled, setVoiceTestEnabled] = useState<boolean>(false);
  const [voiceTestDb, setVoiceTestDb] = useState<number>(-16);
  const [uploadNotice, setUploadNotice] = useState<string | null>(null);
  const [reactionCount, setReactionCount] = useState<number>(0);
  const [assetRev, setAssetRev] = useState<number>(0);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const avatarImgRef = useRef<HTMLCanvasElement | null>(null);
  const talkingImgRef = useRef<HTMLCanvasElement | null>(null);
  const backdropImgRef = useRef<HTMLCanvasElement | null>(null);
  const customBgImgRef = useRef<HTMLCanvasElement | null>(null);
  const particlesRef = useRef<ReactionParticle[]>([]);
  const bounceRef = useRef<number>(0);
  const vtuberRef = useRef(vtuber);
  const effectsRef = useRef(effects);
  const micDbRef = useRef(micLevelDb);
  const voiceTestRef = useRef({ enabled: voiceTestEnabled, db: voiceTestDb });

  vtuberRef.current = vtuber;
  effectsRef.current = effects;
  micDbRef.current = micLevelDb;
  voiceTestRef.current = { enabled: voiceTestEnabled, db: voiceTestDb };

  const prescaleToCanvas = (img: HTMLImageElement, targetW: number, targetH: number) => {
    const off = document.createElement('canvas');
    off.width = targetW;
    off.height = targetH;
    const octx = off.getContext('2d');
    if (octx) {
      octx.drawImage(img, 0, 0, targetW, targetH);
    }
    return off;
  };

  // Preload & prescale avatar & studio backdrop bitmaps once per asset change
  useEffect(() => {
    const img = new Image();
    img.src = vtuber.mode === 'ANIMATED_GIF' && vtuber.gifAvatarUrl
      ? vtuber.gifAvatarUrl
      : vtuber.expressionImageOverrides[vtuber.activeExpression] ||
        vtuber.pngTuber.idleClosedMouthUrl ||
        vtuber.staticPngUrl;
    img.onload = () => {
      avatarImgRef.current = prescaleToCanvas(img, 256, 256);
      setAssetRev((r) => r + 1);
    };
  }, [
    vtuber.mode,
    vtuber.gifAvatarUrl,
    vtuber.staticPngUrl,
    vtuber.pngTuber.idleClosedMouthUrl,
    vtuber.activeExpression,
    vtuber.expressionImageOverrides,
  ]);

  useEffect(() => {
    if (!vtuber.pngTuber.talkingOpenMouthUrl) {
      talkingImgRef.current = null;
      return;
    }
    const img = new Image();
    img.src = vtuber.pngTuber.talkingOpenMouthUrl;
    img.onload = () => {
      talkingImgRef.current = prescaleToCanvas(img, 256, 256);
      setAssetRev((r) => r + 1);
    };
  }, [vtuber.pngTuber.talkingOpenMouthUrl]);

  useEffect(() => {
    const bg = new Image();
    bg.src = defaultBackdropImgUrl;
    bg.onload = () => {
      backdropImgRef.current = prescaleToCanvas(bg, 640, 360);
      setAssetRev((r) => r + 1);
    };
  }, []);

  useEffect(() => {
    if (!vtuber.customBackgroundUrl) {
      customBgImgRef.current = null;
      return;
    }
    const bg = new Image();
    bg.src = vtuber.customBackgroundUrl;
    bg.onload = () => {
      customBgImgRef.current = prescaleToCanvas(bg, 640, 360);
      setAssetRev((r) => r + 1);
    };
  }, [vtuber.customBackgroundUrl]);

  const hasActiveStageMotion =
    voiceTestEnabled ||
    effects.backgroundEffect === 'TGK_GRID_STAGE' ||
    effects.stickers.some((s) => s.active) ||
    (effects.textTemplate.visible && effects.textTemplate.templateId === 'BREAKING_NEWS_TICKER') ||
    reactionCount > 0;

  // Real-time 2D Broadcast Stage Canvas (on-demand when static, paced ~12fps during active motion)
  useEffect(() => {
    let timerId: number | null = null;
    let disposed = false;

    const renderFrame = (nowMs: number) => {
      if (disposed) return;
      const canvas = canvasRef.current;
      if (canvas) {
        const ctx = canvas.getContext('2d');
        if (ctx) {
          const w = canvas.width;
          const h = canvas.height;
          const v = vtuberRef.current;
          const fx = effectsRef.current;
          const effectiveDb = voiceTestRef.current.enabled
            ? voiceTestRef.current.db + Math.sin(nowMs / 130) * 6
            : micDbRef.current;

          const blinkPhase = nowMs % Math.max(1500, v.pngTuber.blinkIntervalMs);
          const isBlinking = blinkPhase > v.pngTuber.blinkIntervalMs - 140;

          const voiceFrame = evaluateVoiceResponsiveAvatar({
            micLevelDbfs: effectiveDb,
            thresholdDb: v.pngTuber.voiceActivationThresholdDb,
            previousBouncePx: bounceRef.current,
            bounceAmplitudePx: v.pngTuber.bounceAmplitudePx,
            isBlinking,
            expression: v.activeExpression,
          });
          bounceRef.current = voiceFrame.bounceOffsetPx;

          ctx.save();
          ctx.clearRect(0, 0, w, h);

          // 1. Apply camera/stage color filter CSS only when non-default
          const filterCss = resolveCanvasFilterCss(fx.cameraFilter, fx.cameraFilterIntensity);
          if (filterCss !== 'none') {
            ctx.filter = filterCss;
          }

          // 2. Render Background + Background Effects
          const drawStudioBackdrop = () => {
            if (fx.backgroundEffect === 'CHROMA_GREEN_KEY' || v.backgroundMode === 'CHROMA_GREEN') {
              ctx.fillStyle = '#00B140';
              ctx.fillRect(0, 0, w, h);
              return;
            }
            if (v.backgroundMode === 'CHROMA_BLUE') {
              ctx.fillStyle = '#0047BB';
              ctx.fillRect(0, 0, w, h);
              return;
            }
            if (v.backgroundMode === 'TRANSPARENT_OVERLAY') {
              const tile = 20;
              for (let y = 0; y < h; y += tile) {
                for (let x = 0; x < w; x += tile) {
                  ctx.fillStyle = ((x / tile + y / tile) % 2 === 0) ? '#141925' : '#0E121B';
                  ctx.fillRect(x, y, tile, tile);
                }
              }
              return;
            }
            if (fx.backgroundEffect === 'TGK_GRID_STAGE') {
              const grad = ctx.createLinearGradient(0, 0, 0, h);
              grad.addColorStop(0, '#070A12');
              grad.addColorStop(0.55, '#0F182B');
              grad.addColorStop(1, '#09111E');
              ctx.fillStyle = grad;
              ctx.fillRect(0, 0, w, h);
              ctx.strokeStyle = 'rgba(0, 229, 255, 0.22)';
              ctx.lineWidth = 1;
              const horizon = h * 0.56;
              for (let i = -8; i <= 8; i++) {
                ctx.beginPath();
                ctx.moveTo(w / 2 + i * 32, horizon);
                ctx.lineTo(w / 2 + i * 150, h);
                ctx.stroke();
              }
              const offset = ((nowMs * 0.04) % 36);
              for (let y = horizon + offset; y < h; y += 36) {
                ctx.beginPath();
                ctx.moveTo(0, y);
                ctx.lineTo(w, y);
                ctx.stroke();
              }
              return;
            }
            if (v.backgroundMode === 'CUSTOM_IMAGE' && customBgImgRef.current) {
              ctx.drawImage(customBgImgRef.current, 0, 0, w, h);
              return;
            }
            if (
              (v.backgroundMode === 'STUDIO_ROOM' || fx.backgroundEffect === 'CUSTOM_IMAGE_REPLACE') &&
              backdropImgRef.current
            ) {
              ctx.save();
              if (fx.backgroundEffect === 'STUDIO_BLUR') {
                ctx.filter = `${filterCss === 'none' ? '' : `${filterCss} `}blur(6px)`;
              } else if (fx.backgroundEffect === 'BOKEH_DEPTH') {
                ctx.filter = `${filterCss === 'none' ? '' : `${filterCss} `}blur(10px) brightness(0.92)`;
              }
              ctx.drawImage(backdropImgRef.current, -12, -12, w + 24, h + 24);
              ctx.restore();
              if (fx.backgroundEffect === 'BOKEH_DEPTH') {
                ctx.fillStyle = 'rgba(0, 229, 255, 0.14)';
                for (let b = 0; b < 6; b++) {
                  const bx = ((b * 173 + nowMs * 0.012) % (w + 60)) - 30;
                  const by = 80 + (b % 3) * 110;
                  ctx.beginPath();
                  ctx.arc(bx, by, 24 + (b % 3) * 12, 0, Math.PI * 2);
                  ctx.fill();
                }
              }
              return;
            }
            ctx.fillStyle = v.backgroundColorHex || '#0B0E14';
            ctx.fillRect(0, 0, w, h);
          };
          drawStudioBackdrop();

          // 3. Custom TGK Effect: Audio-Reactive Halo (behind avatar)
          const cx = v.transform.x * w;
          const cy = v.transform.y * h - (v.mode === 'PNG_TUBER_VOICE_REACTIVE' ? voiceFrame.bounceOffsetPx : 0);
          if (fx.activeCustomTgkEffects.includes('TGK_AUDIO_REACTIVE_RING')) {
            const baseR = 132 * v.transform.scale;
            const pulseR = baseR + voiceFrame.mouthOpenFactor * 28 + Math.sin(nowMs / 240) * 4;
            ctx.save();
            ctx.strokeStyle = voiceFrame.isSpeaking ? 'rgba(0, 229, 255, 0.85)' : 'rgba(40, 123, 255, 0.45)';
            ctx.lineWidth = voiceFrame.isSpeaking ? 4 : 2;
            ctx.beginPath();
            ctx.arc(cx, cy, pulseR, 0, Math.PI * 2);
            ctx.stroke();
            ctx.strokeStyle = 'rgba(139, 92, 246, 0.35)';
            ctx.lineWidth = 2;
            ctx.beginPath();
            ctx.arc(cx, cy, pulseR + 12, 0, Math.PI * 2);
            ctx.stroke();
            ctx.restore();
          }

          // 4. Render VTuber Avatar (2D PNG, PNGTuber Voice-Reactive, GIF, or 3D Architecture Slot)
          if (v.enabled) {
            ctx.save();
            ctx.globalAlpha = v.transform.opacity;
            ctx.translate(cx, cy);
            const tiltRad =
              ((v.transform.rotationDeg +
                (v.mode === 'PNG_TUBER_VOICE_REACTIVE' ? voiceFrame.headTiltDeg : 0)) *
                Math.PI) /
              180;
            ctx.rotate(tiltRad);
            const sx = (v.transform.flipHorizontal ? -1 : 1) * v.transform.scale;
            const sy =
              v.transform.scale *
              (v.mode === 'PNG_TUBER_VOICE_REACTIVE' ? voiceFrame.scaleSquashY : 1);
            ctx.scale(sx, sy);

            if (v.mode === 'EXPANDABLE_3D_RIG') {
              // Architectural 3D Wireframe Readiness Preview (honest — never fakes active 3D runtime)
              ctx.strokeStyle = 'rgba(0, 229, 255, 0.75)';
              ctx.lineWidth = 1.5;
              ctx.beginPath();
              ctx.ellipse(0, -10, 88, 108, 0, 0, Math.PI * 2);
              ctx.stroke();
              ctx.beginPath();
              ctx.ellipse(0, -10, 44, 108, 0, 0, Math.PI * 2);
              ctx.stroke();
              ctx.beginPath();
              ctx.moveTo(-88, -10);
              ctx.lineTo(88, -10);
              ctx.moveTo(0, -118);
              ctx.lineTo(0, 98);
              ctx.stroke();
              ctx.fillStyle = '#0F172A';
              ctx.fillRect(-130, 56, 260, 46);
              ctx.strokeStyle = '#334155';
              ctx.strokeRect(-130, 56, 260, 46);
              ctx.fillStyle = '#00E5FF';
              ctx.font = '600 12px "JetBrains Mono", monospace';
              ctx.textAlign = 'center';
              ctx.fillText('3D VRM / glTF ADAPTER SLOT READY', 0, 76);
              ctx.fillStyle = '#94A3B8';
              ctx.font = '500 10px "Plus Jakarta Sans", sans-serif';
              ctx.fillText('Attach native Filament / VRM plugin to activate', 0, 93);
            } else {
              const activeSprite =
                v.mode === 'PNG_TUBER_VOICE_REACTIVE' && voiceFrame.isSpeaking && talkingImgRef.current
                  ? talkingImgRef.current
                  : avatarImgRef.current;

              const size = 186;
              const exprMeta =
                AVATAR_EXPRESSIONS.find((e) => e.id === v.activeExpression) ?? AVATAR_EXPRESSIONS[0];

              // Soft studio bust frame
              ctx.save();
              ctx.beginPath();
              ctx.roundRect(-size / 2, -size / 2, size, size, 28);
              ctx.clip();
              if (activeSprite) {
                ctx.drawImage(activeSprite, -size / 2, -size / 2, size, size);
              } else {
                ctx.fillStyle = '#181D28';
                ctx.fillRect(-size / 2, -size / 2, size, size);
              }

              // Subtle speaking / expression indicator bar at lower bust rim
              if (v.mode === 'PNG_TUBER_VOICE_REACTIVE') {
                const barW = 76 * (0.25 + 0.75 * voiceFrame.mouthOpenFactor);
                ctx.fillStyle = voiceFrame.isSpeaking ? exprMeta.accentHex : 'rgba(148, 163, 184, 0.35)';
                ctx.beginPath();
                ctx.roundRect(-barW / 2, size / 2 - 14, barW, 5, 3);
                ctx.fill();
              }
              ctx.restore();

              // Crisp frame stroke reacting subtly to voice
              ctx.strokeStyle = voiceFrame.isSpeaking
                ? exprMeta.accentHex
                : 'rgba(255, 255, 255, 0.16)';
              ctx.lineWidth = voiceFrame.isSpeaking ? 2.5 : 1.5;
              ctx.beginPath();
              ctx.roundRect(-size / 2, -size / 2, size, size, 28);
              ctx.stroke();

              // Expression & mode badge tag cleanly tucked below bust
              ctx.fillStyle = 'rgba(11, 14, 20, 0.86)';
              ctx.beginPath();
              ctx.roundRect(-84, size / 2 + 8, 168, 22, 6);
              ctx.fill();
              ctx.fillStyle = exprMeta.accentHex;
              ctx.font = '600 10px "JetBrains Mono", monospace';
              ctx.textAlign = 'center';
              const speakLabel =
                v.mode === 'PNG_TUBER_VOICE_REACTIVE'
                  ? voiceFrame.isSpeaking
                    ? 'TALKING'
                    : 'IDLE'
                  : v.mode === 'ANIMATED_GIF'
                    ? 'GIF RIG'
                    : '2D PNG';
              ctx.fillText(`${exprMeta.label.toUpperCase()} · ${speakLabel}`, 0, size / 2 + 23);
            }
            ctx.restore();
          }

          // Reset filter before sharp HUD/sticker/text overlays
          ctx.filter = 'none';

          // 5. Custom TGK Effects (Scanlines, Chroma Edge, Broadcast Frame)
          if (fx.activeCustomTgkEffects.includes('TGK_HOLO_SCANLINE')) {
            ctx.fillStyle = 'rgba(0, 229, 255, 0.045)';
            for (let y = 0; y < h; y += 6) {
              ctx.fillRect(0, y, w, 2);
            }
          }
          if (fx.activeCustomTgkEffects.includes('TGK_CHROMA_EDGE')) {
            const chromaGrad = ctx.createLinearGradient(0, 0, w, h);
            chromaGrad.addColorStop(0, '#00E5FF');
            chromaGrad.addColorStop(0.5, '#287BFF');
            chromaGrad.addColorStop(1, '#8B5CF6');
            ctx.strokeStyle = chromaGrad;
            ctx.lineWidth = 5;
            ctx.strokeRect(3, 3, w - 6, h - 6);
          }
          if (fx.activeCustomTgkEffects.includes('TGK_BROADCAST_FRAME')) {
            ctx.strokeStyle = 'rgba(0, 229, 255, 0.65)';
            ctx.lineWidth = 2;
            const c = 22;
            const m = 16;
            // 4 precision corner reticles
            ctx.beginPath();
            ctx.moveTo(m, m + c); ctx.lineTo(m, m); ctx.lineTo(m + c, m);
            ctx.moveTo(w - m - c, m); ctx.lineTo(w - m, m); ctx.lineTo(w - m, m + c);
            ctx.moveTo(m, h - m - c); ctx.lineTo(m, h - m); ctx.lineTo(m + c, h - m);
            ctx.moveTo(w - m - c, h - m); ctx.lineTo(w - m, h - m); ctx.lineTo(w - m, h - m - c);
            ctx.stroke();
          }

          // 6. Animated Stickers
          for (const stk of fx.stickers) {
            if (!stk.active) continue;
            const sx = stk.x * w;
            const sy = stk.y * h + Math.sin(nowMs / 320 + sx) * 5;
            ctx.save();
            ctx.translate(sx, sy);
            ctx.scale(stk.scale, stk.scale);
            ctx.fillStyle = 'rgba(15, 23, 42, 0.88)';
            ctx.strokeStyle = '#00E5FF';
            ctx.lineWidth = 1.5;
            ctx.beginPath();
            ctx.roundRect(-54, -20, 108, 40, 10);
            ctx.fill();
            ctx.stroke();
            ctx.fillStyle = '#F8FAFC';
            ctx.font = '700 11px "JetBrains Mono", monospace';
            ctx.textAlign = 'center';
            ctx.fillText(stk.label.toUpperCase(), 0, 4);
            ctx.restore();
          }

          // 7. Animated Reactions Particle Burst
          const nextParticles: ReactionParticle[] = [];
          for (const p of particlesRef.current) {
            p.x += p.vx;
            p.y += p.vy;
            p.vy += 0.03;
            p.life += 1;
            if (p.life < p.maxLife) {
              const alpha = Math.max(0, 1 - p.life / p.maxLife);
              ctx.save();
              ctx.globalAlpha = alpha;
              ctx.fillStyle = p.color;
              ctx.font = `700 ${Math.round(p.size)}px "Plus Jakarta Sans", sans-serif`;
              ctx.textAlign = 'center';
              ctx.fillText(p.glyph, p.x, p.y);
              ctx.restore();
              nextParticles.push(p);
            }
          }
          particlesRef.current = nextParticles;

          // 8. Animated Text Templates
          if (fx.textTemplate.visible) {
            const tpl = fx.textTemplate;
            ctx.save();
            if (tpl.templateId === 'BREAKING_NEWS_TICKER') {
              ctx.fillStyle = 'rgba(11, 14, 20, 0.92)';
              ctx.fillRect(0, h - 44, w, 44);
              ctx.fillStyle = tpl.accentHex;
              ctx.fillRect(0, h - 44, 150, 44);
              ctx.fillStyle = '#0B0E14';
              ctx.font = '700 12px "JetBrains Mono", monospace';
              ctx.textAlign = 'center';
              ctx.fillText(tpl.headline.slice(0, 16), 75, h - 18);
              ctx.fillStyle = '#F8FAFC';
              ctx.font = '600 13px "Plus Jakarta Sans", sans-serif';
              ctx.textAlign = 'left';
              const scrollX = w - ((nowMs * 0.08) % (w + 460));
              ctx.fillText(tpl.subtext, Math.max(166, scrollX), h - 18);
            } else {
              const boxW = Math.min(460, w - 48);
              const boxX = tpl.templateId === 'CREATOR_LOWER_THIRD' ? 28 : (w - boxW) / 2;
              const boxY = tpl.templateId === 'HYPE_BANNER' ? 28 : h - 98;
              ctx.fillStyle = 'rgba(11, 14, 20, 0.9)';
              ctx.strokeStyle = tpl.accentHex;
              ctx.lineWidth = 1.5;
              ctx.beginPath();
              ctx.roundRect(boxX, boxY, boxW, 68, 12);
              ctx.fill();
              ctx.stroke();
              ctx.fillStyle = tpl.accentHex;
              ctx.font = '700 16px "Plus Jakarta Sans", sans-serif';
              ctx.textAlign = 'left';
              ctx.fillText(tpl.headline, boxX + 18, boxY + 29);
              ctx.fillStyle = '#CBD5E1';
              ctx.font = '500 12px "Plus Jakarta Sans", sans-serif';
              ctx.fillText(tpl.subtext, boxX + 18, boxY + 51);
            }
            ctx.restore();
          }

          ctx.restore();
        }
      }
    };

    renderFrame(performance.now());
    if (hasActiveStageMotion) {
      timerId = window.setInterval(() => {
        renderFrame(performance.now());
      }, 90);
    }
    return () => {
      disposed = true;
      if (timerId !== null) window.clearInterval(timerId);
    };
  }, [vtuber, effects, micLevelDb, voiceTestEnabled, voiceTestDb, reactionCount, assetRev, hasActiveStageMotion]);

  const handleFileUpload = (
    e: React.ChangeEvent<HTMLInputElement>,
    slot: 'PNG_IDLE' | 'PNG_TALKING' | 'GIF_AVATAR' | 'CUSTOM_BG',
  ) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const expectedKind =
      slot === 'GIF_AVATAR'
        ? 'GIF_AVATAR'
        : slot === 'CUSTOM_BG'
          ? 'CUSTOM_BACKGROUND'
          : 'PNG_AVATAR';
    const check = validateAvatarUpload(file.name, file.type, file.size, expectedKind);
    if (!check.valid) {
      setUploadNotice(check.error);
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = typeof reader.result === 'string' ? reader.result : null;
      if (!dataUrl) return;
      if (slot === 'PNG_IDLE') {
        setVtuber((prev) => ({
          ...prev,
          staticPngUrl: dataUrl,
          pngTuber: { ...prev.pngTuber, idleClosedMouthUrl: dataUrl },
        }));
        setUploadNotice(`Loaded 2D / PNGTuber Idle sprite: ${file.name}`);
      } else if (slot === 'PNG_TALKING') {
        setVtuber((prev) => ({
          ...prev,
          mode: 'PNG_TUBER_VOICE_REACTIVE',
          pngTuber: { ...prev.pngTuber, talkingOpenMouthUrl: dataUrl },
        }));
        setUploadNotice(`Loaded PNGTuber Talking sprite: ${file.name}`);
      } else if (slot === 'GIF_AVATAR') {
        setVtuber((prev) => ({
          ...prev,
          mode: 'ANIMATED_GIF',
          gifAvatarUrl: dataUrl,
        }));
        setUploadNotice(`Loaded Animated GIF avatar (${file.name}) within 15 MB GPU budget.`);
      } else {
        setVtuber((prev) => ({
          ...prev,
          backgroundMode: 'CUSTOM_IMAGE',
          customBackgroundUrl: dataUrl,
        }));
        setUploadNotice(`Loaded custom VTuber studio background: ${file.name}`);
      }
    };
    reader.readAsDataURL(file);
  };

  const handleTriggerReaction = (type: AnimatedReactionId) => {
    const canvas = canvasRef.current;
    const w = canvas?.width ?? 960;
    const h = canvas?.height ?? 540;
    const nextSeed = Date.now() % 100000;
    particlesRef.current = [
      ...particlesRef.current,
      ...createReactionParticles(type, w, h, nextSeed),
    ].slice(-90);
    setReactionCount((c) => c + 1);
  };

  const toggleCustomEffect = (id: CustomTgkEffectId) => {
    setEffects((prev) => {
      const has = prev.activeCustomTgkEffects.includes(id);
      return {
        ...prev,
        activeCustomTgkEffects: has
          ? prev.activeCustomTgkEffects.filter((e) => e !== id)
          : [...prev.activeCustomTgkEffects, id],
      };
    });
  };

  const activeStickerCount = effects.stickers.filter((s) => s.active).length;

  return (
    <div className="space-y-6">
      {/* Header Row */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-semibold text-white">VTuber &amp; Live Effects Studio</h1>
          <p className="text-xs text-[#94A3B8]">
            2D PNG &amp; voice-responsive PNGTuber rigs, GIF avatars, expandable 3D VRM/glTF
            architecture, camera filters, stickers, reactions, and animated text templates.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1 rounded-lg border border-[#262F42] bg-[#181D28] p-1">
            <button
              type="button"
              onClick={() => setSubPanel('vtuber')}
              className={`rounded-md px-3 py-1.5 text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                subPanel === 'vtuber'
                  ? 'bg-[#287BFF] text-white'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              VTuber Rig
            </button>
            <button
              type="button"
              onClick={() => setSubPanel('effects')}
              className={`rounded-md px-3 py-1.5 text-xs font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                subPanel === 'effects'
                  ? 'bg-[#287BFF] text-white'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              Live Effects
            </button>
          </div>
          <button
            type="button"
            onClick={onOpenChatStudio}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#181D28] px-3 py-2 text-xs font-semibold text-[#00E5FF] hover:bg-[#1E2638] whitespace-nowrap shrink-0 cursor-pointer"
          >
            <MessageSquare className="h-3.5 w-3.5" />
            <span>Unified Chat</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('live-studio')}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#287BFF] px-3.5 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Radio className="h-3.5 w-3.5" />
            <span>Live Console</span>
          </button>
        </div>
      </div>

      {uploadNotice && (
        <div className="flex items-center justify-between gap-3 rounded-lg border border-[#00E5FF]/35 bg-[#00E5FF]/10 px-4 py-2.5 text-xs text-[#E2E8F0]">
          <span>{uploadNotice}</span>
          <button
            type="button"
            onClick={() => setUploadNotice(null)}
            className="font-semibold text-[#00E5FF] hover:underline cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Main Split: Live Broadcast Stage (left) + Control Deck (right) */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12 items-start">
        {/* Dominant Stage Viewport */}
        <section className="xl:col-span-7 rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <div className="flex items-center gap-2 text-white font-semibold">
              <Sparkles className="h-4 w-4 text-[#00E5FF]" />
              <span>Real-Time VTuber &amp; Effects Stage</span>
            </div>
            <div className="flex flex-wrap items-center gap-2 font-mono text-[11px] text-[#94A3B8] tabular-nums">
              <span>{vtuber.mode.replace(/_/g, ' ')}</span>
              <span aria-hidden="true">·</span>
              <span>Filter: {effects.cameraFilter}</span>
              <span aria-hidden="true">·</span>
              <span>{activeStickerCount} Sticker(s)</span>
            </div>
          </div>

          <div className="relative overflow-hidden rounded-lg border border-[#262F42] bg-[#0B0E14] aspect-video">
            <canvas
              ref={canvasRef}
              width={640}
              height={360}
              data-testid="vtuber-effects-canvas"
              className="h-full w-full block object-contain"
            />
          </div>

          {/* Voice-Responsive Reactivity Bar & Quick Trigger Strip */}
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 rounded-lg border border-[#232B3D] bg-[#11151E] p-3 text-xs">
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="inline-flex items-center gap-1.5 font-medium text-white">
                  <Mic className="h-3.5 w-3.5 text-[#00E5FF]" />
                  <span>Voice Reactivity Driver</span>
                </span>
                <button
                  type="button"
                  onClick={() => setVoiceTestEnabled((v) => !v)}
                  className={`rounded-md border px-2.5 py-1 text-[11px] font-semibold whitespace-nowrap cursor-pointer ${
                    voiceTestEnabled
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#181D28] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  {voiceTestEnabled ? 'Stop Mic Test Signal' : 'Test Voice Bounce'}
                </button>
              </div>
              <div className="flex items-center justify-between text-[11px] text-[#94A3B8] font-mono tabular-nums">
                <span>
                  Source: {voiceTestEnabled ? `Test Signal (${voiceTestDb} dBFS)` : `Live Mic (${micLevelDb.toFixed(0)} dBFS)`}
                </span>
                <span>Gate: {vtuber.pngTuber.voiceActivationThresholdDb} dB</span>
              </div>
              {voiceTestEnabled && (
                <input
                  type="range"
                  aria-label="Test voice signal level dBFS"
                  min={-50}
                  max={-4}
                  step={1}
                  value={voiceTestDb}
                  onChange={(e) => setVoiceTestDb(Number(e.target.value))}
                  className="w-full accent-[#00E5FF]"
                />
              )}
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <span className="inline-flex items-center gap-1.5 font-medium text-white">
                  <Zap className="h-3.5 w-3.5 text-[#8B5CF6]" />
                  <span>Quick Animated Reactions</span>
                </span>
                <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                  {reactionCount} triggered
                </span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {ANIMATED_REACTIONS.map((r) => (
                  <button
                    key={r.id}
                    type="button"
                    onClick={() => handleTriggerReaction(r.id)}
                    className="rounded-md border border-[#2B354B] bg-[#181D28] px-2.5 py-1 text-[11px] font-semibold text-[#E2E8F0] hover:border-[#00E5FF] hover:text-[#00E5FF] whitespace-nowrap cursor-pointer"
                  >
                    {r.label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        </section>

        {/* Right Control Deck */}
        <section className="xl:col-span-5 space-y-4 text-xs">
          {subPanel === 'vtuber' ? (
            <>
              {/* Avatar Mode & Expandable 3D Architecture */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-semibold text-white">Avatar Engine Mode</h2>
                  <label className="inline-flex items-center gap-2 text-[#94A3B8] cursor-pointer">
                    <input
                      type="checkbox"
                      checked={vtuber.enabled}
                      onChange={(e) => setVtuber((p) => ({ ...p, enabled: e.target.checked }))}
                      className="accent-[#00E5FF]"
                    />
                    <span>Show Avatar</span>
                  </label>
                </div>
                <div className="grid grid-cols-2 gap-2">
                  {(
                    [
                      ['STATIC_2D_PNG', '2D PNG Avatar'],
                      ['PNG_TUBER_VOICE_REACTIVE', 'PNGTuber (Voice)'],
                      ['ANIMATED_GIF', 'Animated GIF Rig'],
                      ['EXPANDABLE_3D_RIG', '3D Architecture'],
                    ] as Array<[VtuberAvatarMode, string]>
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => setVtuber((p) => ({ ...p, mode: id }))}
                      className={`rounded-lg border px-3 py-2 text-left font-semibold transition-colors whitespace-nowrap cursor-pointer ${
                        vtuber.mode === id
                          ? 'border-[#00E5FF] bg-[#00E5FF]/12 text-[#00E5FF]'
                          : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>

                {vtuber.mode === 'EXPANDABLE_3D_RIG' && (
                  <div className="rounded-lg border border-[#2B354B] bg-[#11151E] p-3 space-y-1.5">
                    <div className="font-semibold text-[#00E5FF]">
                      Expandable 3D Avatar Architecture (VRM / glTF / Live2D)
                    </div>
                    <p className="text-[#94A3B8] leading-relaxed">
                      {EXPANDABLE_3D_AVATAR_BRIDGE.notice}
                    </p>
                    <div className="font-mono text-[11px] text-[#64748B]">
                      Formats: {EXPANDABLE_3D_AVATAR_BRIDGE.supportedFormats.join(' · ')}
                    </div>
                  </div>
                )}

                {/* Asset Uploads: PNG Idle / PNG Talking / Animated GIF / Custom Background */}
                <div className="grid grid-cols-2 gap-2 pt-1">
                  <label className="flex items-center justify-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-medium text-[#CBD5E1] hover:border-[#00E5FF] cursor-pointer">
                    <Upload className="h-3.5 w-3.5 text-[#00E5FF]" />
                    <span>Upload 2D / Idle PNG</span>
                    <input
                      type="file"
                      accept="image/png,image/webp"
                      className="hidden"
                      onChange={(e) => handleFileUpload(e, 'PNG_IDLE')}
                    />
                  </label>
                  <label className="flex items-center justify-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-medium text-[#CBD5E1] hover:border-[#00E5FF] cursor-pointer">
                    <Upload className="h-3.5 w-3.5 text-[#8B5CF6]" />
                    <span>Upload Talking PNG</span>
                    <input
                      type="file"
                      accept="image/png,image/webp"
                      className="hidden"
                      onChange={(e) => handleFileUpload(e, 'PNG_TALKING')}
                    />
                  </label>
                  <label className="flex items-center justify-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-medium text-[#CBD5E1] hover:border-[#00E5FF] cursor-pointer">
                    <ImageIcon className="h-3.5 w-3.5 text-[#22C55E]" />
                    <span>Upload GIF Avatar</span>
                    <input
                      type="file"
                      accept="image/gif"
                      className="hidden"
                      onChange={(e) => handleFileUpload(e, 'GIF_AVATAR')}
                    />
                  </label>
                  <label className="flex items-center justify-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-medium text-[#CBD5E1] hover:border-[#00E5FF] cursor-pointer">
                    <Layers className="h-3.5 w-3.5 text-[#F59E0B]" />
                    <span>Custom Background</span>
                    <input
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      className="hidden"
                      onChange={(e) => handleFileUpload(e, 'CUSTOM_BG')}
                    />
                  </label>
                </div>
              </div>

              {/* Avatar Expressions */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-semibold text-white">Avatar Expressions</h2>
                  <span className="font-mono text-[11px] text-[#94A3B8]">
                    Active: {vtuber.activeExpression}
                  </span>
                </div>
                <div className="grid grid-cols-3 gap-2">
                  {AVATAR_EXPRESSIONS.map((expr) => (
                    <button
                      key={expr.id}
                      type="button"
                      onClick={() =>
                        setVtuber((p) => ({ ...p, activeExpression: expr.id as AvatarExpression }))
                      }
                      className={`rounded-lg border px-2.5 py-2 font-semibold transition-colors whitespace-nowrap cursor-pointer ${
                        vtuber.activeExpression === expr.id
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                          : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      {expr.label}
                    </button>
                  ))}
                </div>
              </div>

              {/* Custom Background & Avatar Positioning */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-4">
                <div className="space-y-2">
                  <h2 className="text-sm font-semibold text-white">Studio Background</h2>
                  <div className="grid grid-cols-3 gap-1.5">
                    {(
                      [
                        ['STUDIO_ROOM', 'Studio Room'],
                        ['SOLID_COLOR', 'Dark Slate'],
                        ['CHROMA_GREEN', 'Chroma Green'],
                        ['CHROMA_BLUE', 'Chroma Blue'],
                        ['TRANSPARENT_OVERLAY', 'Transparent'],
                        ['CUSTOM_IMAGE', 'Custom Image'],
                      ] as Array<[VtuberBackgroundMode, string]>
                    ).map(([id, label]) => (
                      <button
                        key={id}
                        type="button"
                        onClick={() => setVtuber((p) => ({ ...p, backgroundMode: id }))}
                        className={`rounded-md border px-2 py-1.5 text-[11px] font-semibold whitespace-nowrap cursor-pointer ${
                          vtuber.backgroundMode === id
                            ? 'border-[#287BFF] bg-[#287BFF]/20 text-white'
                            : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="space-y-2.5 border-t border-[#262F42] pt-3">
                  <div className="flex items-center justify-between">
                    <h2 className="text-sm font-semibold text-white">Avatar Positioning &amp; Physics</h2>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() =>
                          setVtuber((p) => ({
                            ...p,
                            transform: { ...p.transform, flipHorizontal: !p.transform.flipHorizontal },
                          }))
                        }
                        aria-label="Flip avatar horizontally"
                        className="inline-flex items-center gap-1 rounded border border-[#2B354B] bg-[#11151E] px-2 py-1 text-[11px] text-[#CBD5E1] hover:text-white cursor-pointer"
                      >
                        <FlipHorizontal2 className="h-3 w-3" />
                        <span>Flip</span>
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          setVtuber((p) => ({ ...p, transform: INITIAL_VTUBER_CONFIG.transform }))
                        }
                        aria-label="Reset avatar position"
                        className="inline-flex items-center gap-1 rounded border border-[#2B354B] bg-[#11151E] px-2 py-1 text-[11px] text-[#CBD5E1] hover:text-white cursor-pointer"
                      >
                        <RotateCcw className="h-3 w-3" />
                        <span>Reset</span>
                      </button>
                    </div>
                  </div>

                  <div className="grid grid-cols-2 gap-1.5">
                    {AVATAR_POSITION_PRESETS.map((preset) => (
                      <button
                        key={preset.id}
                        type="button"
                        onClick={() =>
                          setVtuber((p) => ({
                            ...p,
                            transform: clampAvatarTransform({ ...p.transform, ...preset.transform }),
                          }))
                        }
                        className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:border-[#00E5FF] hover:text-[#00E5FF] whitespace-nowrap cursor-pointer"
                      >
                        {preset.label}
                      </button>
                    ))}
                  </div>

                  <div className="grid grid-cols-2 gap-3 pt-1">
                    <label className="space-y-1">
                      <div className="flex justify-between text-[11px] text-[#94A3B8] font-mono tabular-nums">
                        <span>X Position</span>
                        <span>{Math.round(vtuber.transform.x * 100)}%</span>
                      </div>
                      <input
                        type="range"
                        min={10}
                        max={90}
                        value={Math.round(vtuber.transform.x * 100)}
                        onChange={(e) =>
                          setVtuber((p) => ({
                            ...p,
                            transform: clampAvatarTransform({
                              ...p.transform,
                              x: Number(e.target.value) / 100,
                            }),
                          }))
                        }
                        className="w-full accent-[#00E5FF]"
                      />
                    </label>
                    <label className="space-y-1">
                      <div className="flex justify-between text-[11px] text-[#94A3B8] font-mono tabular-nums">
                        <span>Y Position</span>
                        <span>{Math.round(vtuber.transform.y * 100)}%</span>
                      </div>
                      <input
                        type="range"
                        min={15}
                        max={90}
                        value={Math.round(vtuber.transform.y * 100)}
                        onChange={(e) =>
                          setVtuber((p) => ({
                            ...p,
                            transform: clampAvatarTransform({
                              ...p.transform,
                              y: Number(e.target.value) / 100,
                            }),
                          }))
                        }
                        className="w-full accent-[#00E5FF]"
                      />
                    </label>
                    <label className="space-y-1">
                      <div className="flex justify-between text-[11px] text-[#94A3B8] font-mono tabular-nums">
                        <span>Scale</span>
                        <span>{Math.round(vtuber.transform.scale * 100)}%</span>
                      </div>
                      <input
                        type="range"
                        min={35}
                        max={180}
                        value={Math.round(vtuber.transform.scale * 100)}
                        onChange={(e) =>
                          setVtuber((p) => ({
                            ...p,
                            transform: clampAvatarTransform({
                              ...p.transform,
                              scale: Number(e.target.value) / 100,
                            }),
                          }))
                        }
                        className="w-full accent-[#287BFF]"
                      />
                    </label>
                    <label className="space-y-1">
                      <div className="flex justify-between text-[11px] text-[#94A3B8] font-mono tabular-nums">
                        <span>Voice Bounce</span>
                        <span>{vtuber.pngTuber.bounceAmplitudePx} px</span>
                      </div>
                      <input
                        type="range"
                        min={0}
                        max={30}
                        value={vtuber.pngTuber.bounceAmplitudePx}
                        onChange={(e) =>
                          setVtuber((p) => ({
                            ...p,
                            pngTuber: { ...p.pngTuber, bounceAmplitudePx: Number(e.target.value) },
                          }))
                        }
                        className="w-full accent-[#8B5CF6]"
                      />
                    </label>
                  </div>
                </div>
              </div>
            </>
          ) : (
            <>
              {/* Camera Filters & Background Effects */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <h2 className="inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                    <Sliders className="h-4 w-4 text-[#00E5FF]" />
                    <span>Camera Filters</span>
                  </h2>
                  <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                    {Math.round(effects.cameraFilterIntensity * 100)}%
                  </span>
                </div>
                <div className="grid grid-cols-2 gap-1.5">
                  {CAMERA_FILTERS.map((f) => (
                    <button
                      key={f.id}
                      type="button"
                      onClick={() => setEffects((p) => ({ ...p, cameraFilter: f.id }))}
                      className={`rounded-md border px-2.5 py-1.5 text-left text-[11px] font-semibold whitespace-nowrap cursor-pointer ${
                        effects.cameraFilter === f.id
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                          : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      {f.label}
                    </button>
                  ))}
                </div>
                <input
                  type="range"
                  aria-label="Camera filter intensity"
                  min={0}
                  max={100}
                  value={Math.round(effects.cameraFilterIntensity * 100)}
                  onChange={(e) =>
                    setEffects((p) => ({ ...p, cameraFilterIntensity: Number(e.target.value) / 100 }))
                  }
                  className="w-full accent-[#00E5FF]"
                />

                <div className="border-t border-[#262F42] pt-3 space-y-2">
                  <h3 className="text-sm font-semibold text-white">Background Effects</h3>
                  <div className="grid grid-cols-2 gap-1.5">
                    {BACKGROUND_EFFECTS.map((bg) => (
                      <button
                        key={bg.id}
                        type="button"
                        onClick={() => setEffects((p) => ({ ...p, backgroundEffect: bg.id }))}
                        className={`rounded-md border px-2.5 py-1.5 text-left text-[11px] font-semibold whitespace-nowrap cursor-pointer ${
                          effects.backgroundEffect === bg.id
                            ? 'border-[#287BFF] bg-[#287BFF]/20 text-white'
                            : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {bg.label}
                      </button>
                    ))}
                  </div>
                </div>
              </div>

              {/* Animated Stickers & Custom TGK Effects */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
                <h2 className="inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                  <Wand2 className="h-4 w-4 text-[#8B5CF6]" />
                  <span>Animated Stickers &amp; Custom TGK Effects</span>
                </h2>
                <div className="flex flex-wrap gap-1.5">
                  {effects.stickers.map((stk) => (
                    <button
                      key={stk.id}
                      type="button"
                      onClick={() =>
                        setEffects((p) => ({
                          ...p,
                          stickers: p.stickers.map((s) =>
                            s.id === stk.id ? { ...s, active: !s.active } : s,
                          ),
                        }))
                      }
                      className={`rounded-md border px-2.5 py-1.5 text-[11px] font-semibold whitespace-nowrap cursor-pointer ${
                        stk.active
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                          : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {stk.label}
                    </button>
                  ))}
                </div>

                <div className="grid grid-cols-2 gap-1.5 border-t border-[#262F42] pt-3">
                  {CUSTOM_TGK_EFFECTS.map((fx) => {
                    const active = effects.activeCustomTgkEffects.includes(fx.id);
                    return (
                      <button
                        key={fx.id}
                        type="button"
                        onClick={() => toggleCustomEffect(fx.id)}
                        className={`rounded-lg border p-2 text-left transition-colors cursor-pointer ${
                          active
                            ? 'border-[#8B5CF6] bg-[#8B5CF6]/15 text-white'
                            : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        <div className="font-semibold text-[11px]">{fx.label}</div>
                        <div className="mt-0.5 text-[10px] text-[#94A3B8] line-clamp-1">
                          {fx.description}
                        </div>
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Animated Text Templates */}
              <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-semibold text-white">Animated Text Templates</h2>
                  <button
                    type="button"
                    onClick={() =>
                      setEffects((p) => ({
                        ...p,
                        textTemplate: { ...p.textTemplate, visible: !p.textTemplate.visible },
                      }))
                    }
                    className={`rounded-md border px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                      effects.textTemplate.visible
                        ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                        : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                    }`}
                  >
                    {effects.textTemplate.visible ? 'Hide Template' : 'Show On Stage'}
                  </button>
                </div>

                <div className="grid grid-cols-2 gap-1.5">
                  {ANIMATED_TEXT_TEMPLATES.map((tpl) => (
                    <button
                      key={tpl.id}
                      type="button"
                      onClick={() =>
                        setEffects((p) => ({
                          ...p,
                          textTemplate: {
                            ...p.textTemplate,
                            templateId: tpl.id,
                            headline: tpl.defaultHeadline,
                            subtext: tpl.defaultSubtext,
                            visible: true,
                          },
                        }))
                      }
                      className={`rounded-md border px-2.5 py-1.5 text-left text-[11px] font-semibold whitespace-nowrap truncate cursor-pointer ${
                        effects.textTemplate.visible && effects.textTemplate.templateId === tpl.id
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                          : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      {tpl.label}
                    </button>
                  ))}
                </div>

                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <input
                    type="text"
                    aria-label="Template headline"
                    value={effects.textTemplate.headline}
                    onChange={(e) =>
                      setEffects((p) => ({
                        ...p,
                        textTemplate: { ...p.textTemplate, headline: e.target.value },
                      }))
                    }
                    placeholder="Headline text"
                    className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-white"
                  />
                  <input
                    type="text"
                    aria-label="Template subtext"
                    value={effects.textTemplate.subtext}
                    onChange={(e) =>
                      setEffects((p) => ({
                        ...p,
                        textTemplate: { ...p.textTemplate, subtext: e.target.value },
                      }))
                    }
                    placeholder="Subtext or ticker message"
                    className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-white"
                  />
                </div>
              </div>
            </>
          )}
        </section>
      </div>
    </div>
  );
};
