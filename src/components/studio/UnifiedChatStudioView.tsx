import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  MessageSquare,
  Palette,
  Pin,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';
import { StreamDestination, StudioNavId } from '../../studio/studioEngine';
import {
  ChatFontFamily,
  ChatModerationAction,
  ChatOverlayStyleConfig,
  DEFAULT_CHAT_OVERLAY_STYLE,
  buildPlatformChatReadiness,
  clampChatOverlayStyle,
  validateChatModerationAction,
} from '../../studio/vtuberInteraction';

const CHAT_FONTS: readonly ChatFontFamily[] = [
  'Plus Jakarta Sans',
  'Outfit',
  'DM Sans',
  'JetBrains Mono',
  'Bricolage Grotesque',
];

const TEXT_COLOR_SWATCHES = ['#F8FAFC', '#E2E8F0', '#FEF08A', '#BAE6FD'] as const;
const ACCENT_COLOR_SWATCHES = ['#00E5FF', '#287BFF', '#8B5CF6', '#22C55E', '#F59E0B'] as const;

export const UnifiedChatStudioView: React.FC<{
  destinations: StreamDestination[];
  onNavigate: (nav: StudioNavId) => void;
  onOpenVtuberStudio: () => void;
}> = ({ destinations, onNavigate, onOpenVtuberStudio }) => {
  const [filterPlatform, setFilterPlatform] = useState<'ALL' | 'YOUTUBE' | 'FACEBOOK_LIVE'>('ALL');
  const [slowModeSec, setSlowModeSec] = useState<number>(0);
  const [autoHideLinks, setAutoHideLinks] = useState<boolean>(true);
  const [overlayStyle, setOverlayStyle] = useState<ChatOverlayStyleConfig>(
    DEFAULT_CHAT_OVERLAY_STYLE,
  );
  const [moderationNotice, setModerationNotice] = useState<string | null>(null);
  const previewCanvasRef = useRef<HTMLCanvasElement | null>(null);

  const readiness = useMemo(() => buildPlatformChatReadiness(destinations), [destinations]);

  // Render live Chat Overlay Customization Preview onto HTML5 Canvas (structural preview — zero fake viewer messages)
  useEffect(() => {
    const canvas = previewCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const w = canvas.width;
    const h = canvas.height;
    ctx.clearRect(0, 0, w, h);

    // Subtle broadcast canvas backdrop
    const bgGrad = ctx.createLinearGradient(0, 0, w, h);
    bgGrad.addColorStop(0, '#0C111D');
    bgGrad.addColorStop(1, '#121A2C');
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, w, h);

    if (!overlayStyle.enabled) {
      ctx.fillStyle = '#94A3B8';
      ctx.font = '600 13px "Plus Jakarta Sans", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('Chat Overlay Hidden on Stream Output', w / 2, h / 2);
      return;
    }

    const boxW = Math.min(360, w - 32);
    const boxX = overlayStyle.alignRight ? w - boxW - 16 : 16;

    // Highlighted Message Pin Slot Preview (structural template — no simulated user chatter)
    ctx.save();
    ctx.globalAlpha = overlayStyle.messageOpacity;
    ctx.fillStyle = overlayStyle.backgroundColorHex;
    ctx.strokeStyle = overlayStyle.highlightBorderHex;
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.roundRect(boxX, 16, boxW, 56, 10);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = overlayStyle.authorAccentHex;
    ctx.font = `700 ${Math.max(11, overlayStyle.fontSizePx - 2)}px "${overlayStyle.fontFamily}", sans-serif`;
    ctx.textAlign = 'left';
    ctx.fillText(
      overlayStyle.showPlatformBadges ? '[HIGHLIGHTED SLOT · YOUTUBE / FB]' : '[HIGHLIGHTED MESSAGE SLOT]',
      boxX + 12,
      36,
    );
    ctx.fillStyle = overlayStyle.textColorHex;
    ctx.font = `500 ${overlayStyle.fontSizePx}px "${overlayStyle.fontFamily}", sans-serif`;
    ctx.fillText('Pinned verified viewer message appears here', boxX + 12, 58);

    // Standard Feed Slot Geometry Preview
    const visibleSlots = Math.min(3, overlayStyle.maxVisibleMessages);
    for (let i = 0; i < visibleSlots; i++) {
      const y = 84 + i * 40;
      ctx.fillStyle = overlayStyle.backgroundColorHex;
      ctx.strokeStyle = 'rgba(255,255,255,0.12)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.roundRect(boxX, y, boxW, 34, 8);
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = overlayStyle.authorAccentHex;
      ctx.font = `600 ${Math.max(11, overlayStyle.fontSizePx - 2)}px "${overlayStyle.fontFamily}", sans-serif`;
      const prefix = overlayStyle.showPlatformBadges ? (i % 2 === 0 ? '[YT] ' : '[FB] ') : '';
      ctx.fillText(`${prefix}Slot ${i + 1}`, boxX + 12, y + 21);

      ctx.fillStyle = overlayStyle.textColorHex;
      ctx.font = `400 ${Math.max(11, overlayStyle.fontSizePx - 1)}px "${overlayStyle.fontFamily}", sans-serif`;
      ctx.fillText('Awaiting official live chat payload...', boxX + 94, y + 21);
    }
    ctx.restore();
  }, [overlayStyle]);

  const handleTestModerationGuard = (
    platform: 'YOUTUBE' | 'FACEBOOK_LIVE',
    action: ChatModerationAction,
  ) => {
    const verdict = validateChatModerationAction({
      platform,
      connected: false,
      action,
    });
    setModerationNotice(verdict.reason);
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-semibold text-white">Unified Live Chat &amp; Overlay Studio</h1>
          <p className="text-xs text-[#94A3B8]">
            Official YouTube Live Chat API &amp; Meta Graph Live Comments with message highlighting,
            overlay styling, and permission-gated moderation. Zero simulated messages.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={onOpenVtuberStudio}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#181D28] px-3 py-2 text-xs font-semibold text-[#CBD5E1] hover:text-white whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Sparkles className="h-3.5 w-3.5 text-[#8B5CF6]" />
            <span>VTuber &amp; Effects</span>
          </button>
          <button
            type="button"
            onClick={() => onNavigate('multi-stream')}
            className="rounded-lg bg-[#287BFF] px-3.5 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] whitespace-nowrap shrink-0 cursor-pointer"
          >
            Manage Platform Accounts
          </button>
        </div>
      </div>

      {moderationNotice && (
        <div className="flex items-center justify-between gap-3 rounded-lg border border-[#F59E0B]/40 bg-[#F59E0B]/10 px-4 py-2.5 text-xs text-[#FDE68A]">
          <span className="inline-flex items-center gap-2">
            <ShieldAlert className="h-4 w-4 shrink-0 text-[#F59E0B]" />
            <span>{moderationNotice}</span>
          </span>
          <button
            type="button"
            onClick={() => setModerationNotice(null)}
            className="font-semibold text-white hover:underline cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12 items-start">
        {/* Left: Unified Real Chat Stream (Strictly Empty Until Live API Connected) + Overlay Customizer */}
        <div className="xl:col-span-7 space-y-6">
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] flex flex-col min-h-[300px]">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] px-4 py-3 text-xs">
              <div className="flex items-center gap-2">
                <MessageSquare className="h-4 w-4 text-[#00E5FF]" />
                <span className="font-semibold text-white">Unified Live Chat Feed</span>
                <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                  · 0 messages
                </span>
              </div>
              <div className="flex items-center gap-1 rounded-md border border-[#262F42] bg-[#0B0E14] p-0.5">
                {(
                  [
                    ['ALL', 'All Platforms'],
                    ['YOUTUBE', 'YouTube'],
                    ['FACEBOOK_LIVE', 'Facebook Live'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    onClick={() => setFilterPlatform(id)}
                    className={`rounded px-2.5 py-1 text-[11px] font-medium whitespace-nowrap cursor-pointer ${
                      filterPlatform === id
                        ? 'bg-[#287BFF]/25 text-[#00E5FF]'
                        : 'text-[#94A3B8] hover:text-white'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex flex-1 flex-col items-center justify-center p-7 text-center">
              <div className="flex h-11 w-11 items-center justify-center rounded-full border border-[#2B354B] bg-[#11151E] text-[#00E5FF]">
                <MessageSquare className="h-5 w-5" />
              </div>
              <h2 className="mt-3 text-sm font-semibold text-white">
                Waiting for Authorized Live Broadcast Chat
              </h2>
              <p className="mt-1.5 max-w-lg text-xs leading-relaxed text-[#94A3B8]">
                TGK STUDIO never fabricates viewer chat or simulates platform interactions. Real
                viewer messages stream in chronologically here on Android once an OAuth-authorized
                YouTube Live broadcast (`liveChatId`) or App-Review-approved Facebook Live Video is
                active, with one-tap Pin / Highlight onto the stream overlay.
              </p>
              <div className="mt-4 flex flex-wrap justify-center gap-2 font-mono text-[11px] text-[#64748B]">
                <span>Filter: {filterPlatform}</span>
                <span aria-hidden="true">·</span>
                <span>Highlight Pin: Armed</span>
                <span aria-hidden="true">·</span>
                <span>Slow Mode: {slowModeSec === 0 ? 'Off' : `${slowModeSec}s`}</span>
                <span aria-hidden="true">·</span>
                <span>URL Filter: {autoHideLinks ? 'Active' : 'Off'}</span>
              </div>
            </div>
          </section>

          {/* Chat Overlay Customization & Live Style Preview Canvas */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-4 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] pb-3">
              <div className="flex items-center gap-2">
                <Palette className="h-4 w-4 text-[#00E5FF]" />
                <h2 className="text-sm font-semibold text-white">Chat Overlay Customization</h2>
              </div>
              <label className="inline-flex items-center gap-2 text-[#CBD5E1] cursor-pointer">
                <input
                  type="checkbox"
                  checked={overlayStyle.enabled}
                  onChange={(e) =>
                    setOverlayStyle((s) => ({ ...s, enabled: e.target.checked }))
                  }
                  className="accent-[#00E5FF]"
                />
                <span>Render Chat Overlay on Stream</span>
              </label>
            </div>

            <div className="space-y-1.5">
              <div className="flex items-center justify-between text-[11px] text-[#94A3B8]">
                <span>Overlay Geometry &amp; Style Spec Preview</span>
                <span className="font-mono tabular-nums">
                  {Math.round(overlayStyle.messageOpacity * 100)}% Opacity · {overlayStyle.fontSizePx}px
                </span>
              </div>
              <div className="overflow-hidden rounded-lg border border-[#262F42] bg-[#0B0E14]">
                <canvas
                  ref={previewCanvasRef}
                  width={680}
                  height={220}
                  data-testid="chat-overlay-preview-canvas"
                  className="block w-full h-auto"
                />
              </div>
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <label className="space-y-1.5">
                <div className="flex justify-between text-[#94A3B8] font-mono tabular-nums">
                  <span>Message Opacity</span>
                  <span className="text-white">{Math.round(overlayStyle.messageOpacity * 100)}%</span>
                </div>
                <input
                  type="range"
                  aria-label="Chat message opacity"
                  min={20}
                  max={100}
                  value={Math.round(overlayStyle.messageOpacity * 100)}
                  onChange={(e) =>
                    setOverlayStyle((s) =>
                      clampChatOverlayStyle({ ...s, messageOpacity: Number(e.target.value) / 100 }),
                    )
                  }
                  className="w-full accent-[#00E5FF]"
                />
              </label>

              <label className="space-y-1.5">
                <div className="flex justify-between text-[#94A3B8] font-mono tabular-nums">
                  <span>Font Size</span>
                  <span className="text-white">{overlayStyle.fontSizePx} px</span>
                </div>
                <input
                  type="range"
                  aria-label="Chat font size"
                  min={11}
                  max={24}
                  value={overlayStyle.fontSizePx}
                  onChange={(e) =>
                    setOverlayStyle((s) =>
                      clampChatOverlayStyle({ ...s, fontSizePx: Number(e.target.value) }),
                    )
                  }
                  className="w-full accent-[#287BFF]"
                />
              </label>

              <label className="space-y-1.5">
                <span className="block text-[#94A3B8]">Font Family</span>
                <select
                  aria-label="Chat overlay font family"
                  value={overlayStyle.fontFamily}
                  onChange={(e) =>
                    setOverlayStyle((s) => ({
                      ...s,
                      fontFamily: e.target.value as ChatFontFamily,
                    }))
                  }
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white"
                >
                  {CHAT_FONTS.map((f) => (
                    <option key={f} value={f}>
                      {f}
                    </option>
                  ))}
                </select>
              </label>

              <div className="space-y-1.5">
                <span className="block text-[#94A3B8]">Overlay Alignment &amp; Badges</span>
                <div className="grid grid-cols-3 gap-1.5">
                  <button
                    type="button"
                    onClick={() => setOverlayStyle((s) => ({ ...s, alignRight: false }))}
                    className={`rounded-md border py-1.5 font-semibold cursor-pointer ${
                      !overlayStyle.alignRight
                        ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                        : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                    }`}
                  >
                    Left
                  </button>
                  <button
                    type="button"
                    onClick={() => setOverlayStyle((s) => ({ ...s, alignRight: true }))}
                    className={`rounded-md border py-1.5 font-semibold cursor-pointer ${
                      overlayStyle.alignRight
                        ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                        : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                    }`}
                  >
                    Right
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setOverlayStyle((s) => ({ ...s, showPlatformBadges: !s.showPlatformBadges }))
                    }
                    className={`rounded-md border py-1.5 font-semibold cursor-pointer ${
                      overlayStyle.showPlatformBadges
                        ? 'border-[#287BFF] bg-[#287BFF]/20 text-white'
                        : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                    }`}
                  >
                    Badges
                  </button>
                </div>
              </div>

              <div className="space-y-1.5">
                <span className="block text-[#94A3B8]">Message Text Color</span>
                <div className="flex flex-wrap gap-1.5">
                  {TEXT_COLOR_SWATCHES.map((hex) => (
                    <button
                      key={hex}
                      type="button"
                      onClick={() => setOverlayStyle((s) => ({ ...s, textColorHex: hex }))}
                      className={`rounded border px-2 py-1 font-mono text-[11px] cursor-pointer ${
                        overlayStyle.textColorHex === hex
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-white'
                          : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                      }`}
                    >
                      {hex}
                    </button>
                  ))}
                </div>
              </div>

              <div className="space-y-1.5">
                <span className="block text-[#94A3B8]">Author &amp; Highlight Accent</span>
                <div className="flex flex-wrap gap-1.5">
                  {ACCENT_COLOR_SWATCHES.map((hex) => (
                    <button
                      key={hex}
                      type="button"
                      onClick={() =>
                        setOverlayStyle((s) => ({
                          ...s,
                          authorAccentHex: hex,
                          highlightBorderHex: hex,
                        }))
                      }
                      className={`rounded border px-2 py-1 font-mono text-[11px] cursor-pointer ${
                        overlayStyle.authorAccentHex === hex
                          ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-white'
                          : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                      }`}
                    >
                      {hex}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </section>
        </div>

        {/* Right: Platform Integration Status & Official Moderation Controls */}
        <div className="xl:col-span-5 space-y-4 text-xs">
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
            <div className="flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-[#00E5FF]" />
              <h2 className="text-sm font-semibold text-white">Official Chat API Readiness</h2>
            </div>

            <div className="space-y-2.5">
              {readiness.map((ch) => (
                <div
                  key={ch.platform}
                  className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3 space-y-1.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold text-white">{ch.title}</span>
                    <span className="font-mono text-[10px] text-[#00E5FF]">
                      {ch.configuredAccounts} linked · {ch.statusLabel}
                    </span>
                  </div>
                  <p className="text-[#94A3B8] leading-relaxed">{ch.policyNote}</p>
                  <div className="font-mono text-[10px] text-[#64748B]">
                    {ch.apiEndpointSummary}
                  </div>
                </div>
              ))}

              <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3 space-y-1">
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-white">Custom RTMP Relays</span>
                  <span className="font-mono text-[10px] text-[#64748B]">Media Transport Only</span>
                </div>
                <p className="text-[#94A3B8]">
                  Standard RTMP/RTMPS carries video and audio frames only and exposes no chat API.
                </p>
              </div>
            </div>
          </section>

          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-white">Moderation Controls</h2>
              <span className="inline-flex items-center gap-1 font-mono text-[10px] text-[#94A3B8]">
                <Pin className="h-3 w-3 text-[#8B5CF6]" />
                <span>API-Gated</span>
              </span>
            </div>

            <div>
              <label className="mb-1.5 block text-[#94A3B8]">YouTube Slow Mode Interval</label>
              <div className="grid grid-cols-4 gap-1.5">
                {[0, 5, 15, 30].map((sec) => (
                  <button
                    key={sec}
                    type="button"
                    onClick={() => setSlowModeSec(sec)}
                    className={`rounded border py-1.5 font-mono cursor-pointer ${
                      slowModeSec === sec
                        ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-[#00E5FF]'
                        : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                    }`}
                  >
                    {sec === 0 ? 'Off' : `${sec}s`}
                  </button>
                ))}
              </div>
            </div>

            <label className="flex items-center justify-between pt-1 cursor-pointer">
              <span className="text-[#CBD5E1]">Auto-hide unverified URLs in overlay</span>
              <input
                type="checkbox"
                checked={autoHideLinks}
                onChange={(e) => setAutoHideLinks(e.target.checked)}
                className="accent-[#00E5FF]"
              />
            </label>

            <div className="border-t border-[#262F42] pt-3 space-y-2">
              <div className="text-[11px] font-semibold text-white">
                Platform Moderation Actions (Requires Active Live Session)
              </div>
              <div className="grid grid-cols-2 gap-1.5">
                <button
                  type="button"
                  onClick={() => handleTestModerationGuard('YOUTUBE', 'DELETE_MESSAGE')}
                  className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:border-[#F59E0B] cursor-pointer"
                >
                  YouTube: Delete Msg
                </button>
                <button
                  type="button"
                  onClick={() => handleTestModerationGuard('YOUTUBE', 'TIMEOUT_USER_300S')}
                  className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:border-[#F59E0B] cursor-pointer"
                >
                  YouTube: Timeout 5m
                </button>
                <button
                  type="button"
                  onClick={() => handleTestModerationGuard('FACEBOOK_LIVE', 'HIDE_COMMENT')}
                  className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:border-[#F59E0B] cursor-pointer"
                >
                  Facebook: Hide Cmt
                </button>
                <button
                  type="button"
                  onClick={() => handleTestModerationGuard('FACEBOOK_LIVE', 'BAN_USER')}
                  className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-[11px] font-medium text-[#64748B] hover:border-[#F59E0B] cursor-pointer"
                >
                  Facebook: Ban (N/A)
                </button>
              </div>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
};
