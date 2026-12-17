import React, { useRef, useEffect, useState } from 'react';
import { Mic, MicOff, Camera, CameraOff, RotateCcw, Square, Loader2, X, ChevronDown, MessageSquare, Layers, Settings } from 'lucide-react';
import { TGKLogo } from '../ui/TGKLogo';

interface StreamDestination {
  id: string;
  platform: 'YOUTUBE' | 'FACEBOOK_LIVE' | 'CUSTOM_RTMP';
  label: string;
  status: 'IDLE' | 'CONNECTING' | 'LIVE' | 'RECONNECTING' | 'FAILED' | 'ENDED';
}

interface CleanLiveTabProps {
  isLive: boolean;
  streamTime: number;
  destinations: StreamDestination[];
  onToggleMic: () => void;
  onToggleCamera: () => void;
  onSwitchCamera: () => void;
  onEndStream: () => void;
  onOpenChat: () => void;
  onOpenOverlays: () => void;
  onOpenSettings: () => void;
  micEnabled: boolean;
  cameraEnabled: boolean;
  previewSrc?: string;
}

const STATUS_COLORS = {
  IDLE: 'text-[#94A3B8]',
  CONNECTING: 'text-[#F59E0B]',
  LIVE: 'text-[#10B981]',
  RECONNECTING: 'text-[#F59E0B]',
  FAILED: 'text-[#EF4444]',
  ENDED: 'text-[#8B5CF6]',
};

const STATUS_DOT = {
  IDLE: 'bg-[#94A3B8]',
  CONNECTING: 'bg-[#F59E0B] animate-pulse',
  LIVE: 'bg-[#10B981] animate-pulse',
  RECONNECTING: 'bg-[#F59E0B] animate-pulse',
  FAILED: 'bg-[#EF4444]',
  ENDED: 'bg-[#8B5CF6]',
};

const formatTime = (sec: number) => {
  const h = Math.floor(sec / 3600).toString().padStart(2, '0');
  const m = Math.floor((sec % 3600) / 60).toString().padStart(2, '0');
  const s = (sec % 60).toString().padStart(2, '0');
  return `${h}:${m}:${s}`;
};

export const CleanLiveTab: React.FC<CleanLiveTabProps> = ({
  isLive,
  streamTime,
  destinations,
  onToggleMic,
  onToggleCamera,
  onSwitchCamera,
  onEndStream,
  onOpenChat,
  onOpenOverlays,
  onOpenSettings,
  micEnabled,
  cameraEnabled,
  previewSrc,
}) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const [showDestinationDetails, setShowDestinationDetails] = useState(false);

  useEffect(() => {
    if (videoRef.current && previewSrc) {
      videoRef.current.srcObject = null;
      videoRef.current.src = previewSrc;
      videoRef.current.play().catch(() => {});
    }
  }, [previewSrc]);

  const liveDestinations = destinations.filter(d => d.status === 'LIVE' || d.status === 'CONNECTING' || d.status === 'RECONNECTING');

  return (
    <div className="flex flex-col h-screen bg-[#08090F] text-white relative">
      {/* Big Preview - Full Screen */}
      <div className="relative flex-1 w-full">
        {previewSrc && cameraEnabled ? (
          <video
            ref={videoRef}
            autoPlay
            playsInline
            muted
            className="w-full h-full object-cover"
          />
        ) : (
          <div className="w-full h-full flex flex-col items-center justify-center bg-[#08090F]">
            <Camera className="w-16 h-16 text-[#262F42]" />
            <p className="mt-4 text-[#64748B]">Camera Off</p>
            <p className="text-xs text-[#475569]">Enable camera in controls</p>
          </div>
        )}

        {/* Top Bar - Status & Timer */}
        <div className="absolute top-0 left-0 right-0 p-4 flex items-start justify-between pointer-events-none">
          <div className="pointer-events-auto flex items-center gap-3">
            {/* Live Indicator */}
            {isLive && (
              <div className="flex items-center gap-2 bg-black/60 backdrop-blur-sm px-3 py-1.5 rounded-full border border-[#EF4444]/30">
                <span className="w-2 h-2 rounded-full bg-[#EF4444] animate-pulse" />
                <span className="text-xs font-bold text-white font-mono tracking-wider">LIVE</span>
              </div>
            )}
            {/* Timer */}
            <div className="bg-black/60 backdrop-blur-sm px-4 py-1.5 rounded-full border border-white/10 font-mono text-sm tabular-nums">
              {formatTime(streamTime)}
            </div>
          </div>

          <div className="pointer-events-auto flex items-center gap-2">
            {/* Destination Status Pills */}
            <div className="flex items-center gap-1.5 bg-black/60 backdrop-blur-sm px-3 py-1.5 rounded-full border border-white/10">
              {liveDestinations.slice(0, 3).map((dest) => (
                <div key={dest.id} className="flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-[#08090F]/80">
                  <span className={`w-1.5 h-1.5 rounded-full ${STATUS_DOT[dest.status]}`} />
                  <span className={`text-xs font-medium ${STATUS_COLORS[dest.status]}`}>{dest.platform === 'YOUTUBE' ? 'YT' : dest.platform === 'FACEBOOK_LIVE' ? 'FB' : 'RTMP'}</span>
                </div>
              ))}
              {liveDestinations.length > 3 && (
                <span className="text-xs text-[#94A3B8] px-2">+{liveDestinations.length - 3}</span>
              )}
            </div>

            {/* Settings */}
            <button
              onClick={onOpenSettings}
              className="p-2 rounded-xl bg-black/60 backdrop-blur-sm border border-white/10 hover:bg-black/80 transition-colors"
              aria-label="Settings"
            >
              <Settings className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Bottom Controls */}
        <div className="absolute bottom-0 left-0 right-0 p-4 pb-safe pointer-events-none">
          <div className="pointer-events-auto flex items-center justify-between max-w-4xl mx-auto">
            {/* Left: Chat & Overlays */}
            <div className="flex items-center gap-2">
              <button
                onClick={onOpenChat}
                className="p-3 rounded-xl bg-black/60 backdrop-blur-sm border border-white/10 hover:bg-black/80 transition-colors"
                aria-label="Chat"
              >
                <MessageSquare className="w-6 h-6" />
              </button>
              <button
                onClick={onOpenOverlays}
                className="p-3 rounded-xl bg-black/60 backdrop-blur-sm border border-white/10 hover:bg-black/80 transition-colors"
                aria-label="Overlays"
              >
                <Layers className="w-6 h-6" />
              </button>
            </div>

            {/* Center: Main Controls */}
            <div className="flex items-center gap-3">
              {/* Mic */}
              <button
                onClick={onToggleMic}
                className={`p-3 rounded-xl transition-colors ${
                  micEnabled
                    ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_20px_rgba(204,255,0,0.4)]'
                    : 'bg-[#EF4444]/20 text-[#EF4444] border border-[#EF4444]/30 hover:bg-[#EF4444]/30'
                }`}
                aria-label={micEnabled ? 'Mute Mic' : 'Unmute Mic'}
              >
                {micEnabled ? <Mic className="w-6 h-6" /> : <MicOff className="w-6 h-6" />}
              </button>

              {/* Camera Toggle */}
              <button
                onClick={onToggleCamera}
                className={`p-3 rounded-xl transition-colors ${
                  cameraEnabled
                    ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_20px_rgba(204,255,0,0.4)]'
                    : 'bg-[#EF4444]/20 text-[#EF4444] border border-[#EF4444]/30 hover:bg-[#EF4444]/30'
                }`}
                aria-label={cameraEnabled ? 'Disable Camera' : 'Enable Camera'}
              >
                {cameraEnabled ? <Camera className="w-6 h-6" /> : <CameraOff className="w-6 h-6" />}
              </button>

              {/* Switch Camera */}
              <button
                onClick={onSwitchCamera}
                className="p-3 rounded-xl bg-black/60 backdrop-blur-sm border border-white/10 hover:bg-black/80 transition-colors"
                aria-label="Switch Camera"
              >
                <RotateCcw className="w-6 h-6" />
              </button>

              {/* End Stream - Big Red Button */}
              <button
                onClick={onEndStream}
                className="px-6 py-3 rounded-xl bg-[#EF4444] text-white font-bold text-base shadow-[0_0_30px_rgba(239,68,68,0.4)] hover:bg-[#F43F5E] transition-colors flex items-center gap-2"
                aria-label="End Stream"
              >
                <Square className="w-5 h-5" />
                <span>END</span>
              </button>
            </div>

            {/* Right: Destination Details Toggle */}
            <button
              onClick={() => setShowDestinationDetails(!showDestinationDetails)}
              className="p-3 rounded-xl bg-black/60 backdrop-blur-sm border border-white/10 hover:bg-black/80 transition-colors"
              aria-label="Destination Details"
            >
              <ChevronDown className={`w-6 h-6 transition-transform ${showDestinationDetails ? 'rotate-180' : ''}`} />
            </button>
          </div>
        </div>
      </div>

      {/* Destination Details Panel - Slide Up */}
      {showDestinationDetails && (
        <div className="fixed bottom-0 left-0 right-0 z-50 animate-slide-up">
          <div className="bg-[#11131E] border-t border-[#1E2136] rounded-t-2xl p-4 pb-safe max-h-[60vh] overflow-y-auto">
            <div className="flex items-center justify-between mb-4">
              <h3 className="font-semibold text-white">Stream Destinations</h3>
              <button
                onClick={() => setShowDestinationDetails(false)}
                className="p-2 rounded-xl bg-[#1E2136] hover:bg-[#262F42] transition-colors"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
            <div className="space-y-3">
              {destinations.map((dest) => (
                <div
                  key={dest.id}
                  className={`flex items-center gap-3 p-3 rounded-xl border ${
                    dest.status === 'LIVE'
                      ? 'border-[#10B981]/30 bg-[#10B981]/10'
                      : dest.status === 'CONNECTING' || dest.status === 'RECONNECTING'
                      ? 'border-[#F59E0B]/30 bg-[#F59E0B]/10'
                      : dest.status === 'FAILED'
                      ? 'border-[#EF4444]/30 bg-[#EF4444]/10'
                      : 'border-[#262F42] bg-[#0E1018]'
                  }`}
                >
                  <div className="w-10 h-10 rounded-lg flex items-center justify-center bg-[#08090F] border border-[#262F42]">
                    {PLATFORM_ICONS[dest.platform]}
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="font-medium text-white truncate">{dest.label}</span>
                      <span className={`text-xs font-medium px-2 py-0.5 rounded ${STATUS_COLORS[dest.status]}`}>
                        {dest.status}
                      </span>
                    </div>
                    <div className="text-xs text-[#64748B] truncate font-mono">{dest.platform}</div>
                  </div>
                  <span className={`w-2 h-2 rounded-full ${STATUS_DOT[dest.status]}`} />
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

// Need to define PLATFORM_ICONS here or import
const PLATFORM_ICONS = {
  YOUTUBE: (
    <svg viewBox="0 0 24 24" fill="currentColor" className="w-5 h-5">
      <path d="M23.498 6.186a3.166 3.166 0 0 0-2.122-2.136C19.505 3.545 12 3.545 12 3.545s-7.505 0-9.377.505A3.166 3.166 0 0 0 .502 6.186C0 8.07 0 12 0 12s0 3.93.502 5.814a3.166 3.166 0 0 0 2.122 2.136c1.871.505 9.376.505 9.376.505s7.505 0 9.377-.505a3.166 3.166 0 0 0 2.122-2.136C24 15.93 24 12 24 12s0-3.93-.502-5.814zM9.545 15.568V8.432L15.818 12l-6.273 3.568z" />
    </svg>
  ),
  FACEBOOK_LIVE: (
    <svg viewBox="0 0 24 24" fill="#1877F2" className="w-5 h-5">
      <path d="M24 12.073c0-6.627-5.373-12-12-12S0 5.446 0 12.073c0 5.992 3.88 10.997 9.119 11.931v-8.495H7.077V12h2.113V8.73c0-2.089 1.275-3.192 3.143-3.192.895 0 1.666.067 1.89.098v2.121h-1.292c-1.011 0-1.206.491-1.206 1.21v1.495h2.309l-.308 2.42H13.5V24c5.236-.933 9.119-5.938 9.119-11.928z" />
    </svg>
  ),
  CUSTOM_RTMP: (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="w-5 h-5">
      <path d="M13 2L3 14h9l-1 8 10-12h-9l1-8z" />
    </svg>
  ),
};