import React, { useState, useRef, useEffect, useCallback } from 'react';
import { TGKLogo } from '../ui/TGKLogo';
import {
  Mic,
  Layers,
  Layout,
  Grid2x2,
  Activity,
  MessageSquare,
  Users,
  Wifi,
  Cpu,
  Thermometer,
  ShieldCheck,
  BarChart2,
  Play,
  StopCircle,
  ArrowRight,
  ChevronRight,
  Settings,
  Monitor,
  Camera,
  MicOff,
  Eye,
  Lock,
  Maximize2,
  Save,
  Home,
  Film,
  Image,
  User,
  Trash2,
  Scissors,
  Share2,
  MoreVertical,
  Folder,
  Pin,
  X,
  CheckCircle2,
  Clock,
  TrendingUp,
  Youtube,
  Facebook,
} from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { Toggle } from '../ui/Toggle';
import { Input } from '../ui/Input';
import { Slider } from '../ui/Slider';
import { TGK_COLORS } from '../theme';
import { OverlayEditorView } from '../../../components/studio/OverlayEditorView';
import { OverlayLayer } from '../../../studio/studioEngine';

interface UnifiedLiveStudioProps {
  onBack: () => void;
  onEndStream: () => void;
  overlays: OverlayLayer[];
  activeStream: MediaStream | null;
  onAddOverlay: (layer: OverlayLayer) => void;
  onUpdateOverlay: (id: string, patch: Partial<OverlayLayer>) => void;
  onRemoveOverlay: (id: string) => void;
  onMoveLayer: (id: string, direction: 'UP' | 'DOWN') => void;
  onReplaceOverlays: (layers: OverlayLayer[]) => void;
}

export function UnifiedLiveStudio({
  onBack,
  onEndStream,
  overlays,
  activeStream,
  onAddOverlay,
  onUpdateOverlay,
  onRemoveOverlay,
  onMoveLayer,
  onReplaceOverlays,
}: UnifiedLiveStudioProps) {
  const [activeTab, setActiveTab] = useState<
    'AUDIO' | 'OVERLAYS' | 'SCENES' | 'DUAL' | 'HEALTH'
  >('AUDIO');
  const [isLive, setIsLive] = useState(false);
  const [streamTime, setStreamTime] = useState(0);
  const [micLevel, setMicLevel] = useState(-60);
  const [gameLevel, setGameLevel] = useState(-60);
  const [micVolume, setMicVolume] = useState(100);
  const [gameVolume, setGameVolume] = useState(80);
  const [noiseSuppression, setNoiseSuppression] = useState(true);
  const [audioSync, setAudioSync] = useState(0);
  const [monitorAudio, setMonitorAudio] = useState(false);

  useEffect(() => {
    if (!isLive) return;
    const timer = setInterval(() => setStreamTime(t => t + 1), 1000);
    return () => clearInterval(timer);
  }, [isLive]);

  useEffect(() => {
    if (!isLive) return;
    const timer = setInterval(() => {
      setMicLevel(Math.floor(Math.random() * 20) - 50);
      setGameLevel(Math.floor(Math.random() * 15) - 45);
    }, 100);
    return () => clearInterval(timer);
  }, [isLive]);

  const formatTime = (sec: number) => {
    const h = Math.floor(sec / 3600).toString().padStart(2, '0');
    const m = Math.floor((sec % 3600) / 60).toString().padStart(2, '0');
    const s = (sec % 60).toString().padStart(2, '0');
    return h + ':' + m + ':' + s;
  };

  const tabs = [
    { id: 'AUDIO', label: 'Audio Mixer', icon: Mic },
    { id: 'OVERLAYS', label: 'Overlays', icon: Layers },
    { id: 'SCENES', label: 'Scenes', icon: Layout },
    { id: 'DUAL', label: 'Dual Layout', icon: Grid2x2 },
    { id: 'HEALTH', label: 'Stream Health', icon: Activity },
  ];

  const pulseClass = 'h-2 w-2 rounded-full animate-pulse ' + (isLive ? 'bg-[#EF4444]' : 'bg-[#94A3B8]');
  const liveTextClass = 'font-bold ' + (isLive ? 'text-[#EF4444]' : 'text-[#94A3B8]');
  const headerButtonClass = 'shadow-[0_0_20px_rgba(204,255,0,0.4)] ' + (isLive ? 'bg-[#EF4444]' : '');
  const liveButtonClass = isLive
    ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.5)] border-[#CCFF00]'
    : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED] text-[#94A3B8]';
  const standbyButtonClass = isLive
    ? 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED] text-[#94A3B8]'
    : 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.5)] border-[#CCFF00]';
  const goLiveButtonClass = 'shadow-[0_0_20px_rgba(204,255,0,0.4)] ' + (isLive ? 'bg-[#EF4444]' : '');
  const tabButtonClass = (tabId: string) =>
    'px-4 py-2 rounded-xl text-xs font-bold transition-all flex items-center gap-1.5 ' + (
      activeTab === tabId
        ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.4)]'
        : 'text-[#94A3B8] hover:text-white hover:border-[#7C3AED]/30 border-transparent'
    );
  const bottomButtonClass = 'shadow-[0_0_20px_rgba(204,255,0,0.4)] ' + (isLive ? 'bg-[#EF4444]' : '');

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] flex flex-col">
      <header className="h-16 border-b border-[#1E2136] bg-[#08090F]/95 px-6 flex items-center justify-between sticky top-0 z-20">
        <div className="flex items-center gap-4">
          <button
            onClick={onBack}
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
          >
            <ChevronRight size={18} className="rotate-180" />
          </button>
          <div className="flex items-center gap-3">
            <div className={pulseClass} />
            <span className={liveTextClass}>
              {isLive ? '\u2022 LIVE' : '\u2022 STANDBY'}
            </span>
            <span className="ml-4 text-[#94A3B8] text-sm font-mono">
              {formatTime(streamTime)}
            </span>
          </div>
        </div>
        <div className="flex items-center gap-2 text-xs font-mono text-[#94A3B8]">
          <TGKLogo variant="wordmark" size="sm" />
          <span className="px-2 py-0.5 rounded border border-[#1A1D2E]">1080p 60fps</span>
          <span className="px-2 py-0.5 rounded border border-[#1A1D2E]">5.8 Mbps</span>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="ghost" size="sm" onClick={onEndStream} disabled={!isLive}>
            <StopCircle size={16} /> End Stream
          </Button>
          <Button
            variant="primary"
            size="sm"
            onClick={() => setIsLive(!isLive)}
            className={headerButtonClass}
          >
            {isLive ? <StopCircle size={16} /> : <Play size={16} />}
            {isLive ? 'Stop Stream' : 'Start Stream'}
          </Button>
        </div>
      </header>

      <div className="flex-1 relative overflow-hidden">
        <div className="absolute inset-0 bg-[#050508] z-0">
          <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
        </div>

        <div className="absolute top-6 right-6 w-64 h-36 rounded-xl border border-[#262940] bg-[#08090F] shadow-[0_0_20px_rgba(0,0,0,0.8)] z-10 overflow-hidden group">
          <div className="w-full h-full bg-[#08090F] flex items-center justify-center text-[#666] text-xs">
            Facecam Preview
            {isLive && <span className="ml-2 text-[#10B981] font-bold">\u2022 LIVE</span>}
          </div>
          <div className="absolute top-2 left-2 px-2 py-0.5 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#94A3B8] border border-[#262940]">
            TGK CAM
          </div>
          <div className="absolute bottom-2 right-2 px-2 py-0.5 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#CCFF00] border border-[#CCFF00]/50 opacity-0 group-hover:opacity-100 transition-opacity">
            Dual: ON
          </div>
        </div>

        <div className="absolute left-6 top-1/4 -translate-y-1/4 z-20 w-20 flex flex-col gap-2">
          <button
            className={"w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center " + standbyButtonClass}
            disabled={isLive}
          >
            <ShieldCheck size={24} />
          </button>
          <button
            className={"w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center " + liveButtonClass}
            disabled={!isLive}
          >
            <Mic size={24} />
          </button>
          <button
            className={"w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center " + liveButtonClass}
            disabled={!isLive}
          >
            <Camera size={24} />
          </button>
          <button
            className="w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center text-[#94A3B8] hover:border-[#7C3AED] border-[#262940] bg-[#11131E]/50"
          >
            <MessageSquare size={24} />
          </button>
          <button
            onClick={() => setIsLive(false)}
            className="w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center text-[#EF4444] hover:border-[#EF4444] border-[#EF4444]/50 bg-[#EF4444]/10"
          >
            <StopCircle size={28} />
          </button>
        </div>

        <div className="absolute bottom-0 left-0 right-0 h-[calc(100vh-80px)] min-h-[480px] bg-gradient-to-t from-[#08090F] to-transparent z-30 pt-6 px-6 flex flex-col">
          <div className="flex gap-1 mb-4 flex-wrap">
            {tabs.map((tab) => (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id as 'AUDIO' | 'DUAL' | 'HEALTH' | 'OVERLAYS' | 'SCENES')}
                className={tabButtonClass(tab.id)}
              >
                <tab.icon size={16} />
                {tab.label}
              </button>
            ))}
          </div>

          <div className="flex-1 overflow-hidden">
            {activeTab === 'AUDIO' && <AudioMixerTab />}
            {activeTab === 'OVERLAYS' && (
              <OverlayEditorView
                overlays={overlays}
                activeStream={activeStream}
                onAddOverlay={onAddOverlay}
                onUpdateOverlay={onUpdateOverlay}
                onRemoveOverlay={onRemoveOverlay}
                onMoveLayer={onMoveLayer}
                onReplaceOverlays={onReplaceOverlays}
                onNavigate={() => {}}
              />
            )}
            {activeTab === 'SCENES' && <ScenesTab />}
            {activeTab === 'DUAL' && <DualLayoutTab />}
            {activeTab === 'HEALTH' && <StreamHealthTab />}
          </div>

          <div className="mt-4 flex items-center justify-between pt-4 border-t border-[#1A1D2E]">
            <div className="text-xs text-[#94A3B8] flex items-center gap-2">
              <TGKLogo variant="wordmark" size="xs" />
              <span className="px-2 py-0.5 rounded bg-[#CCFF00]/20 text-[#CCFF00] font-bold">Multi-stream Ready</span>
            </div>
            <div className="flex items-center gap-2">
              <Button variant="outline" size="sm">
                <Settings size={16} /> Settings
              </Button>
              <Button
                variant="primary"
                size="md"
                onClick={() => setIsLive(!isLive)}
                className={goLiveButtonClass}
              >
                {isLive ? <StopCircle size={18} /> : <Play size={18} />}
                {isLive ? 'Stop Stream' : 'Go Live'}
              </Button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function AudioMixerTab() {
  const [micVol, setMicVol] = useState(100);
  const [gameVol, setGameVol] = useState(80);
  const [noiseSupp, setNoiseSupp] = useState(true);
  const [audioSync, setAudioSync] = useState(0);
  const [monitorAudio, setMonitorAudio] = useState(false);
  const [micLevel, setMicLevel] = useState(-45);
  const [gameLevel, setGameLevel] = useState(-35);

  useEffect(() => {
    const timer = setInterval(() => {
      setMicLevel(Math.floor(Math.random() * 20) - 55);
      setGameLevel(Math.floor(Math.random() * 15) - 40);
    }, 100);
    return () => clearInterval(timer);
  }, []);

  const sourceButtonClass = (selected: boolean) =>
    'px-3 py-1 rounded-lg border text-xs transition-colors ' + (
      selected
        ? 'bg-[#CCFF00]/30 border-[#CCFF00] text-[#08090F]'
        : 'border-[#262940] bg-transparent text-[#94A3B8]'
    );

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 h-full">
      <Card className="h-full">
        <div className="flex items-center justify-between mb-4">
          <h3 className="text-sm font-bold text-[#CCFF00] flex items-center gap-2">
            <Mic size={18} /> Microphone
          </h3>
          <span className="px-2 py-0.5 rounded bg-[#10B981]/20 text-[#10B981] text-[10px] border border-[#10B981]/40">
            Active
          </span>
        </div>

        <div className="space-y-5">
          <div>
            <div className="text-[#94A3B8] text-xs uppercase tracking-wider mb-2">Input Source</div>
            <div className="flex flex-wrap gap-2">
              {['Phone Mic', 'External Mic', 'USB-C Mic', 'Bluetooth Mic'].map((m, i) => (
                <button
                  key={i}
                  className={sourceButtonClass(i === 0)}
                >
                  {m}
                </button>
              ))}
            </div>
          </div>

          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-[#94A3B8] text-xs">Microphone Volume</span>
              <span className="text-[#CCFF00] font-bold text-sm">{micVol}%</span>
            </div>
            <Slider
              value={micVol}
              min={0}
              max={100}
              label="Microphone Volume"
              onChange={setMicVol}
            />
            <div className="flex justify-between text-[10px] text-[#666]">
              <span>-60dB</span><span>-40</span><span>-30</span><span>-12dB</span><span>0 dB</span>
            </div>
          </div>

          <div className="h-1 w-full rounded-full bg-[#262940] overflow-hidden">
            <div
              className="h-full bg-gradient-to-r from-[#22D3EE] to-[#CCFF00] shadow-[0_0_10px_rgba(204,255,0,0.4)]"
              style={{ width: Math.min(100, Math.max(0, (micLevel + 60) * 2.5)) + '%' }}
            />
          </div>
          <div className="flex justify-between text-[10px] text-[#666] mb-3">
            <span>-60dB</span><span>-40</span><span>-30</span><span>-12dB</span><span>0 dB</span>
          </div>

          <div className="flex flex-wrap gap-2">
            <Button variant="outline" size="sm" className="flex-1 bg-[#CCFF00]/20 border-[#CCFF00]/40 text-[#CCFF00]">
              Noise Suppression
            </Button>
            <Button variant="outline" size="sm">Audio Sync: {audioSync}ms</Button>
            <Button variant="outline" size="sm">Monitor Audio</Button>
          </div>

          <div className="mt-6 pt-6 border-t border-[#1A1D2E]">
            <div className="flex items-center justify-between mb-3">
              <span className="text-[#94A3B8] text-xs">Internal Game Audio</span>
              <span className="text-[#22D3EE] font-bold text-sm">{gameVol}%</span>
            </div>
            <Slider value={gameVol} min={0} max={100} label="Game Audio Volume" onChange={setGameVol} />
            <div className="h-1 w-full rounded-full bg-[#262940] overflow-hidden">
              <div
                className="h-full bg-gradient-to-r from-[#22D3EE] to-[#00FFFF] shadow-[0_0_10px_rgba(34,211,238,0.4)]"
                style={{ width: Math.min(100, Math.max(0, (gameLevel + 60) * 2.5)) + '%' }}
              />
            </div>
            <div className="flex justify-between text-[10px] text-[#666]">
              <span>-60dB</span><span>-40</span><span>-30</span><span>-18dB</span><span>0 dB</span>
            </div>
          </div>
        </div>
      </Card>

      <Card className="h-full">
        <h3 className="text-sm font-bold text-[#CCFF00] mb-4 flex items-center gap-2">
          <Settings size={18} /> Master Controls
        </h3>
        <div className="space-y-5">
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-[#94A3B8] text-xs">Master Volume</span>
              <span className="text-[#F8FAFC] font-bold text-sm">100%</span>
            </div>
            <Slider value={100} min={0} max={100} label="Master Volume" onChange={() => {}} />
          </div>
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-[#94A3B8] text-xs">Limiter Ceiling</span>
              <span className="text-[#F8FAFC] font-bold text-sm">-1.0 dB</span>
            </div>
            <Slider value={-1} min={-6} max={0} step={0.5} label="Limiter Ceiling" onChange={() => {}} />
          </div>
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-[#94A3B8] text-xs">Audio Sync Offset</span>
              <span className="text-[#F8FAFC] font-bold text-sm">0 ms</span>
            </div>
            <Slider value={0} min={-500} max={500} step={10} label="Audio Sync Offset" onChange={() => {}} />
          </div>

          <div className="pt-6 border-t border-[#1A1D2E] space-y-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Mic size={16} className="text-[#CCFF00]" />
                <span className="text-sm font-bold">Noise Suppression</span>
              </div>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked={true} readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
            </div>
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <MicOff size={16} className="text-[#CCFF00]" />
                <span className="text-sm font-bold">Monitor Audio</span>
              </div>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked={false} readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
            </div>
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Settings size={16} className="text-[#CCFF00]" />
                <span className="text-sm font-bold">Auto Gain Control</span>
              </div>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked={true} readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
            </div>
          </div>
        </div>
      </Card>
    </div>
  );
}

function OverlaysTab() {
  const [overlays] = useState([
    { id: '1', name: 'TGK LIVE Banner', position: 'Active', active: true, thumbnail: 'TGK LIVE' },
    { id: '2', name: 'Channel Watermark', position: 'Top-Right', active: true, thumbnail: 'TGK' },
    { id: '3', name: 'Live Subscriber Alert', position: 'Bottom-Center', active: true, thumbnail: 'SUB' },
    { id: '4', name: 'Chat Box', position: 'Bottom-Left', active: false, thumbnail: 'CHAT' },
    { id: '5', name: 'Donation Alert', position: 'Center', active: false, thumbnail: '$' },
  ]);

  const overlayRowClass = (active: boolean) =>
    'flex items-center justify-between p-4 rounded-xl border transition-all duration-200 ' + (
      active
        ? 'bg-gradient-to-r from-[#CCFF00]/20 to-transparent border-[#CCFF00] ring-1 ring-[#CCFF00]/50 shadow-[0_0_20px_rgba(204,255,0,0.15)]'
        : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40'
    );

  return (
    <div className="h-full flex flex-col">
      <div className="mb-4">
        <div className="text-[#94A3B8] text-xs font-bold mb-3 uppercase tracking-wider">Quick Add</div>
        <div className="flex flex-wrap gap-3">
          {['+ Logo', '+ Text', '+ Alert', '+ Score', '+ Image', '+ Browser'].map((item) => (
            <button key={item} className="px-5 py-2 rounded-xl border border-[#262940] bg-[#11131E]/50 text-[#94A3B8] text-sm font-medium hover:border-[#CCFF00] hover:text-[#CCFF00] transition-colors">
              {item}
            </button>
          ))}
        </div>
      </div>
      <Card className="flex-1 overflow-hidden">
        <div className="flex items-center justify-between mb-4">
          <h3 className="text-sm font-bold text-[#CCFF00]">Overlays ({overlays.length})</h3>
        </div>
        <div className="space-y-2 overflow-y-auto h-[calc(100%-60px)]">
          {overlays.map((overlay) => (
            <div
              key={overlay.id}
              className={overlayRowClass(overlay.active)}
            >
              <div className="flex items-center gap-4">
                <div className="w-10 h-10 rounded border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] font-bold text-[#CCFF00]">
                  {overlay.thumbnail}
                </div>
                <div>
                  <div className="text-sm font-bold">{overlay.name}</div>
                  <div className="text-[10px] text-[#666]">{overlay.position}</div>
                </div>
              </div>
              <div className="flex gap-2">
                <button className="w-8 h-8 rounded border border-[#262940] hover:border-[#10B981] text-[#94A3B8] flex items-center justify-center transition-colors">
                  <Eye size={16} className={overlay.active ? 'text-[#10B981]' : 'text-[#666]'} />
                </button>
                <button className="w-8 h-8 rounded border border-[#262940] hover:border-[#7C3AED] text-[#94A3B8] flex items-center justify-center transition-colors">
                  <Lock size={16} />
                </button>
                <button className="w-8 h-8 rounded border border-[#262940] hover:border-[#7C3AED] text-[#94A3B8] flex items-center justify-center transition-colors">
                  <Maximize2 size={16} />
                </button>
                <button className="w-8 h-8 rounded border border-[#EF4444]/40 hover:border-[#EF4444] text-[#EF4444] flex items-center justify-center transition-colors">
                  <Trash2 size={16} />
                </button>
              </div>
            </div>
          ))}
        </div>
      </Card>
    </div>
  );
}

function ScenesTab() {
  const [scenes] = useState([
    { name: 'Gaming Main', sources: ['Game Capture', 'Facecam', 'Mic'], active: true },
    { name: 'BRB Screen', sources: ['Image', 'Text'], active: false },
    { name: 'Intro Sequence', sources: ['Video', 'Audio'], active: false },
    { name: 'Outro Screen', sources: ['Image', 'Social Links'], active: false },
    { name: 'Portrait Stream', sources: ['Game Capture', 'Chat'], active: false },
  ]);

  const sceneButtonClass = (active: boolean) =>
    'flex items-center justify-between p-4 rounded-xl border transition-colors w-full text-left ' + (
      active
        ? 'bg-[#CCFF00]/20 border-[#CCFF00] shadow-[0_0_15px_rgba(204,255,0,0.3)]'
        : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40'
    );

  return (
    <div className="h-full flex flex-col">
      <Card className="flex-1 overflow-hidden">
        <h3 className="text-sm font-bold text-[#CCFF00] mb-4">Scenes ({scenes.length})</h3>
        <div className="space-y-2 overflow-y-auto h-[calc(100%-60px)]">
          {scenes.map((scene, i) => (
            <button
              key={scene.name}
              className={sceneButtonClass(scene.active)}
            >
              <div className="flex items-center gap-3">
                <div className="w-8 h-8 rounded border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] font-bold text-[#CCFF00]">
                  {i + 1}
                </div>
                <div>
                  <div className="text-xs font-bold">{scene.name}</div>
                  <div className="text-[10px] text-[#666]">{scene.sources.join(' \u2022 ')}</div>
                </div>
              </div>
              <div className="flex items-center gap-2">
                {scene.active && (
                  <span className="px-2 py-0.5 rounded bg-[#10B981]/20 text-[#10B981] text-[10px] border border-[#10B981]/40">
                    Active
                  </span>
                )}
                <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#94A3B8]"><path d="M5 12h14M12 5l7 7-7 7" /></svg>
              </div>
            </button>
          ))}
        </div>
      </Card>
    </div>
  );
}

function DualLayoutTab() {
  const [selectedLayout, setSelectedLayout] = useState('blur');

  const layoutButtonClass = (selected: boolean) =>
    'flex flex-col items-center gap-3 p-4 rounded-xl border transition-all duration-200 ' + (
      selected
        ? 'bg-[#CCFF00]/20 border-[#CCFF00] shadow-[0_0_20px_rgba(204,255,0,0.25)]'
        : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40'
    );

  return (
    <div className="h-full flex flex-col">
      <Card className="mb-4">
        <div className="flex items-center gap-2 mb-4">
          <Grid2x2 size={20} className="text-[#CCFF00]" />
          <h2 className="text-lg font-bold">Dual Layout Editor</h2>
        </div>

        <div className="grid grid-cols-2 gap-4 mb-6">
          <div className="relative aspect-[9/16] rounded-2xl border border-[#262940] bg-[#08090F] overflow-hidden">
            <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
            <div className="absolute inset-0 flex flex-col items-center justify-center p-4">
              <div className="w-20 h-12 rounded-lg border border-[#22D3EE]/50 bg-[#08090F] flex items-center justify-center text-[10px] text-[#22D3EE] mb-3">Facecam</div>
              <div className="w-full h-full bg-[#050508] flex items-center justify-center text-[#666] text-[10px]">Portrait Gameplay</div>
            </div>
            <div className="absolute inset-0 border border-[#CCFF00]/30 rounded-2xl pointer-events-none" />
            <div className="absolute top-2 left-2 text-[10px] text-[#666] font-mono">9:16 \u2022 1080\u00d71920</div>
            <div className="absolute bottom-2 left-2 px-2 py-1 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#CCFF00] border border-[#CCFF00]/50">
              Portrait 9:16
            </div>
          </div>
          <div className="relative aspect-[16/9] rounded-2xl border border-[#262940] bg-[#08090F] overflow-hidden">
            <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
            <div className="absolute inset-0 flex items-center justify-center p-4">
              <div className="w-24 h-16 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] text-[#666]">Facecam</div>
              <div className="w-full h-full bg-[#050508] flex items-center justify-center text-[#666] text-[10px]">Landscape Gameplay</div>
            </div>
            <div className="absolute inset-0 border border-[#22D3EE]/30 rounded-2xl pointer-events-none" />
            <div className="absolute top-2 left-2 text-[10px] text-[#666] font-mono">16:9 \u2022 1920\u00d71080</div>
            <div className="absolute bottom-2 left-2 px-2 py-1 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#22D3EE] border border-[#22D3EE]/50">
              Landscape 16:9
            </div>
          </div>
        </div>

        <div className="mb-6">
          <div className="text-[#94A3B8] text-xs font-bold mb-3 uppercase tracking-wider">Layout Presets</div>
          <div className="grid grid-cols-4 gap-4">
            {[
              { id: 'blur', name: 'Blurred Fill', icon: <div className="w-8 h-8 rounded bg-gradient-to-br from-[#22D3EE] to-[#CCFF00]" /> },
              { id: 'split', name: 'Top-Bottom Split', icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F] flex items-center justify-center"><span className="text-[10px]">\u2550</span></div> },
              { id: 'pip', name: 'Corner PIP', icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F] relative"><div className="absolute -right-1 -bottom-1 w-4 h-4 bg-[#CCFF00]" /></div> },
              { id: 'stretch', name: 'Full Stretch', icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F}"><div className="absolute inset-1 border-2 border-[#CCFF00]/50" /></div> },
            ].map((item) => (
              <button
                key={item.id}
                onClick={() => setSelectedLayout(item.id)}
                className={layoutButtonClass(selectedLayout === item.id)}
              >
                <div className="w-12 h-12 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center">
                  {item.icon}
                </div>
                <span className="text-xs font-bold text-center">{item.name}</span>
              </button>
            ))}
          </div>
        </div>

        <div className="pt-4 border-t border-[#1A1D2E] space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <svg width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M4 4v5m0 5h5m-9-5h3m3 3H2m11-2v3m0 0v-3m0 13v-6m0 6l3-3m-3 3l3 3" /></svg>
              <span className="text-sm font-bold">Sync Overlays on Both Frames</span>
            </div>
            <div className="relative w-14 h-7">
              <input type="checkbox" checked={true} readOnly className="sr-only peer" />
              <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
            </div>
          </div>
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <svg width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M21 12a9 9 0 01-9 9m9-9a9 9 0 00-9-9m9 9H3m9 9a9 9 0 01-9-9m9 9c1.657 0 3-1.343 3-9m0 18c-1.657 0-3-1.343-3-9m0 9a9 9 0 019-9" /></svg>
              <span className="text-sm font-bold">Show Safe Area Guides</span>
            </div>
            <div className="relative w-14 h-7">
              <input type="checkbox" checked={true} readOnly className="sr-only peer" />
              <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
            </div>
          </div>
        </div>
      </Card>

      <div className="text-xs text-[#666] text-center">
        Simultaneous dual output streams to both Portrait & Landscape destinations.
      </div>
    </div>
  );
}

function StreamHealthTab() {
  const [chatMessages] = useState([
    { user: 'Rahul_Retro', msg: 'Bro that jump was insane! \ud83d\udd25', platform: 'YT', color: 'text-[#FF0000]' },
    { user: 'PixelMaster', msg: 'No-death run incoming??', platform: 'YT', color: 'text-[#FF0000]' },
    { user: 'GamerHub', msg: 'This strategy works so well!', platform: 'FB', color: 'text-[#1877F2]' },
    { user: 'SpeedRunnerX', msg: 'PB incoming! \ud83d\ude80', platform: 'YT', color: 'text-[#FF0000]' },
  ]);

  return (
    <div className="h-full grid grid-cols-1 lg:grid-cols-2 gap-4">
      <Card className="lg:col-span-2 mb-4">
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-2">
            <BarChart2 className="h-5 w-5 text-[#22D3EE]" />
            <h2 className="text-lg font-bold">Bitrate & Performance</h2>
          </div>
          <span className="text-[#CCFF00] font-bold text-sm">6.0 Mbps \u2022 60 fps \u2022 0.1% Drop</span>
        </div>

        <div className="h-32 w-full rounded-xl border border-[#262940] bg-[#08090F] mb-4 relative overflow-hidden">
          <div className="absolute inset-0 opacity-10 bg-[url('https://www.transparenttextures.com/patterns/geometry.png')]" />
          <div className="absolute inset-0 flex items-end">
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[40%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[60%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[35%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[55%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[45%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[50%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[42%] animate-pulse" />
            <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[48%] animate-pulse" />
          </div>
        </div>

        <div className="grid grid-cols-4 gap-4 text-xs">
          <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
            <Cpu className="h-4 w-4 text-[#94A3B8]" />
            <span className="font-bold">CPU 42%</span>
          </div>
          <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
            <Thermometer className="h-4 w-4 text-[#94A3B8]" />
            <span className="font-bold">Temp 38\u00b0C</span>
          </div>
          <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
            <Wifi className="h-4 w-4 text-[#94A3B8]" />
            <span className="font-bold">RTT 24 ms</span>
          </div>
          <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
            <ShieldCheck className="h-4 w-4 text-[#10B981]" />
            <span className="font-bold text-[#10B981]">Healthy</span>
          </div>
        </div>
      </Card>

      <Card className="h-full">
        <div className="flex items-center gap-2 mb-4">
          <Monitor className="h-5 w-5 text-[#22D3EE]" />
          <h2 className="text-lg font-bold">Live Channels Status</h2>
        </div>
        <div className="space-y-3">
          {[
            { name: 'YouTube 1 (@tgkretrolive)', viewers: '1,240 viewers', bitrate: '3.2 Mbps', color: 'text-[#FF0000]', icon: Youtube },
            { name: 'YouTube 2 (@pammunes)', viewers: '640 viewers', bitrate: '3.2 Mbps', color: 'text-[#FF0000]', icon: Youtube },
            { name: 'Facebook Live', viewers: '210 viewers', bitrate: '3.2 Mbps', color: 'text-[#1877F2]', icon: Facebook },
          ].map((ch) => (
            <div key={ch.name} className="flex items-center justify-between p-3 rounded-xl border border-[#262940] bg-[#11131E]/50">
              <div className="flex items-center gap-3">
                <div className="w-2 h-2 rounded-full bg-[#10B981]" />
                <div className="w-8 h-8 rounded border border-[#262940] flex items-center justify-center text-[10px] font-bold">
                  <ch.icon size={14} className={ch.color} />
                </div>
                <div>
                  <div className="text-sm font-bold">{ch.name}</div>
                  <div className="text-[10px] text-[#10B981] font-bold">Healthy \u2022 {ch.bitrate}</div>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <Users className="w-4 h-4 text-[#94A3B8]" />
                <span className="text-[#94A3B8] font-mono text-sm">{ch.viewers}</span>
              </div>
            </div>
          ))}
        </div>
      </Card>

      <Card className="h-full lg:col-span-2">
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-2">
            <MessageSquare className="h-5 w-5 text-[#22D3EE]" />
            <h2 className="text-lg font-bold">Unified Chat Moderation</h2>
          </div>
          <div className="flex items-center gap-2">
            <span className="text-[#94A3B8] text-xs">Slow Mode</span>
            <div className="relative w-14 h-7">
              <input type="checkbox" checked={true} readOnly className="sr-only peer" />
              <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
            </div>
            <span className="px-2 py-0.5 rounded border border-[#CCFF00] text-[#CCFF00] text-[10px] font-bold">ON</span>
            <span className="px-2 py-0.5 rounded border border-[#262940] text-[#94A3B8] text-[10px]">5s</span>
          </div>
        </div>
        <div className="space-y-3 max-h-96 overflow-y-auto">
          {chatMessages.map((chat) => (
            <div key={chat.user} className="flex gap-3 p-3 rounded-xl border border-[#262940] bg-[#11131E]/50">
              <div className="w-8 h-8 rounded border border-[#262940] flex items-center justify-center text-[10px] font-bold">
                <span className={chat.color}>{chat.platform}</span>
              </div>
              <div className="flex-1">
                <div className="flex items-baseline gap-1">
                  <span className="text-xs font-bold">{chat.user}</span>
                  <span className="text-[10px] text-[#666]">{chat.platform}</span>
                </div>
                <div className="text-[#94A3B8] text-sm">{chat.msg}</div>
              </div>
              <div className="flex gap-1 opacity-0 group-hover:opacity-100">
                <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#10B981] text-[#94A3B8] flex items-center justify-center"><Pin size={14} /></button>
                <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#EF4444] text-[#94A3B8] flex items-center justify-center"><X size={14} /></button>
                <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#7C3AED] text-[#94A3B8] flex items-center justify-center"><MoreVertical size={14} /></button>
              </div>
            </div>
          ))}
        </div>
        <div className="mt-3 text-[10px] text-[#666] flex gap-2">
          <span>All Chats</span><span>\u2022</span><span className="text-[#94A3B8] font-bold">Auto-Moderator Active</span>
        </div>
      </Card>
    </div>
  );
}
