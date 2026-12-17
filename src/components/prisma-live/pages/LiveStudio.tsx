import React, { useState } from 'react';
import { Mic, Layers, Layout, Grid2x2, StopCircle, Play, ArrowRight, Camera, MessageSquare, ShieldCheck } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface LiveStudioProps {
  onBack: () => void;
}

export function LiveStudio({ onBack }: LiveStudioProps) {
  const [activeTab, setActiveTab] = useState<'AUDIO' | 'OVERLAYS' | 'SCENES' | 'DUAL'>('AUDIO');
  const [isLive, setIsLive] = useState(false);

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] flex flex-col">
      {/* Top Bar */}
      <header className="h-16 border-b border-[#1E2136] bg-[#08090F]/95 px-6 flex items-center justify-between sticky top-0 z-20">
        <div className="flex items-center gap-4">
          <button
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
            onClick={onBack}
          >
            <ArrowRight size={18} className="rotate-180" />
          </button>
          <div className="h-2 w-2 rounded-full bg-[#EF4444] animate-pulse" />
          <span className="text-[#EF4444] font-bold">• LIVE</span>
          <span className="ml-4 text-[#94A3B8] text-sm font-mono">00:42:18</span>
        </div>
        <div className="flex items-center gap-2 text-xs font-mono text-[#94A3B8]">
          <TGKLogo variant="wordmark" size="xs" />
          <span className="px-2 py-0.5 rounded border border-[#1A1D2E]">1080p 60fps</span>
          <span className="px-2 py-0.5 rounded border border-[#1A1D2E]">5.8 Mbps</span>
        </div>
      </header>

      {/* Main Content */}
      <div className="flex-1 relative overflow-hidden">
        {/* Preview Background */}
        <div className="absolute inset-0 bg-[#050508] z-0">
          <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
        </div>

        {/* Facecam Overlay (Top Right) */}
        <div className="absolute top-6 right-6 w-64 h-36 rounded-xl border border-[#262940] bg-[#08090F] shadow-[0_0_20px_rgba(0,0,0,0.8)] z-10 overflow-hidden">
          <div className="w-full h-full bg-[#08090F] flex items-center justify-center text-[#666] text-xs">
            Facecam Preview
          </div>
          <div className="absolute top-2 left-2 px-2 py-0.5 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#94A3B8] border border-[#262940]">
            TGK CAM
          </div>
        </div>

        {/* Left Controls */}
        <div className="absolute left-6 top-1/4 -translate-y-1/4 z-20 w-20 flex flex-col gap-2">
          {[
            { icon: <ShieldCheckIcon size={24} />, label: 'BRB', active: false },
            { icon: <Mic size={24} />, label: 'Mic', active: true },
            { icon: <Camera size={24} />, label: 'Cam', active: false },
            { icon: <MessageSquare size={24} />, label: 'Chat', active: false },
            { icon: <StopCircle size={28} className="text-[#EF4444]" />, label: 'STOP', active: false },
          ].map((item, idx) => (
            <button
              key={item.label}
              className={`w-12 h-12 rounded-xl border transition-all duration-200 flex items-center justify-center ${
                item.active
                  ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.5)] border-[#CCFF00]'
                  : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED] text-[#94A3B8]'
              }`}
            >
              {item.icon}
            </button>
          ))}
        </div>

        {/* Bottom Studio Controls */}
        <div className="absolute bottom-0 left-0 right-0 h-80 bg-gradient-to-t from-[#08090F] to-transparent z-30 pt-6 px-6">
          {/* Tabs */}
          <div className="flex gap-1 mb-4">
            {[
              { id: 'AUDIO', label: 'Audio Mixer', icon: Mic },
              { id: 'OVERLAYS', label: 'Overlays', icon: Layers },
              { id: 'SCENES', label: 'Scenes', icon: Layout },
              { id: 'DUAL', label: 'Dual Layout', icon: Grid2x2 },
            ].map((tab) => (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id as 'AUDIO' | 'OVERLAYS' | 'SCENES' | 'DUAL')}
                className={`px-4 py-2 rounded-xl text-xs font-bold transition-all ${
                  activeTab === tab.id
                    ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.4)]'
                    : 'text-[#94A3B8] hover:text-white hover:border-[#7C3AED]/30 border-transparent'
                }`}
              >
                {tab.icon ? <tab.icon size={16} className="mr-1.5" /> : null}
                {tab.label}
              </button>
            ))}
          </div>

          {/* Tab Content */}
          <div className="grid grid-cols-3 gap-4">
            {activeTab === 'AUDIO' && (
              <div className="col-span-2">
                <AudioMixerPreview />
              </div>
            )}
            {activeTab === 'OVERLAYS' && <OverlaysPreview />}
            {activeTab === 'SCENES' && <ScenesPreview />}
            {activeTab === 'DUAL' && <DualLayoutPreview />}
          </div>

          {/* Bottom Action Bar */}
          <div className="mt-6 flex items-center justify-between">
            <div className="text-xs text-[#94A3B8] flex items-center gap-2">
              <TGKLogo variant="wordmark" size="xs" />
              <span className="px-2 py-0.5 rounded bg-[#CCFF00]/20 text-[#CCFF00] font-bold">Multi-stream Ready</span>
            </div>
            <Button variant="primary" size="lg" onClick={() => setIsLive(!isLive)}>
              {isLive ? <Play size={20} /> : <StopCircle size={20} className="text-[#08090F]" />}
              {isLive ? 'Stop Stream' : 'Start Stream'}
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}

// --- Sub Previews ---

function ShieldCheckIcon({ size = 24 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" />
    </svg>
  );
}

function AudioMixerPreview() {
  return (
    <Card className="h-full">
      <div className="flex items-center justify-between mb-4">
        <h3 className="text-sm font-bold text-[#CCFF00]">Audio Mixer</h3>
        <span className="px-2 py-0.5 rounded bg-[#10B981]/20 text-[#10B981] text-[10px] border border-[#10B981]/40">Live Output</span>
      </div>

      <div className="space-y-5">
        <div>
          <div className="flex items-center gap-2 mb-2">
            <span className="text-xs text-[#94A3B8] uppercase tracking-wider">Input Source</span>
            <div className="flex gap-2">
              {['Phone Mic', 'External Mic', 'USB-C Mic', 'Bluetooth Mic'].map((m, i) => (
                <button key={i} className={`px-3 py-1 rounded-lg border text-xs transition-colors ${i === 0 ? 'bg-[#CCFF00]/30 border-[#CCFF00] text-[#08090F]' : 'border-[#262940] bg-transparent text-[#94A3B8]'}`}>
                  {m}
                </button>
              ))}
            </div>
          </div>

          <div className="flex items-end justify-between gap-3 mb-3">
            <div className="flex-1">
              <div className="text-[#94A3B8] text-xs">Microphone Volume</div>
              <div className="flex items-center justify-between">
                <span className="text-[#CCFF00] font-bold text-sm">100%</span>
                <span className="text-[#94A3B8] text-xs">Active</span>
              </div>
            </div>
          </div>
          <div className="h-1 w-full rounded-full bg-[#262940] overflow-hidden">
            <div className="h-full bg-gradient-to-r from-[#22D3EE] to-[#CCFF00] w-[92%] shadow-[0_0_10px_rgba(204,255,0,0.4)]" />
          </div>
          <div className="flex justify-between text-[10px] text-[#666] mb-3">
            <span>-60dB</span><span>-40</span><span>-30</span><span>-12dB</span><span>0 dB</span>
          </div>
          <div className="flex gap-2">
            <Button variant="outline" size="sm" className="flex-1 bg-[#CCFF00]/20 border-[#CCFF00]/40 text-[#CCFF00]">
              Noise Suppression
            </Button>
            <Button variant="outline" size="sm">Audio Sync (0ms)</Button>
            <Button variant="outline" size="sm">Monitor Audio</Button>
          </div>

          <div className="mt-6 pt-6 border-t border-[#1A1D2E]">
            <div className="flex items-end justify-between gap-3 mb-3">
              <div className="flex-1">
                <div className="text-[#94A3B8] text-xs">Internal Game Audio</div>
                <div className="flex items-center justify-between">
                  <span className="text-[#22D3EE] font-bold text-sm">80%</span>
                  <span className="text-[#94A3B8] text-xs">Normal</span>
                </div>
              </div>
            </div>
            <div className="h-1 w-full rounded-full bg-[#262940] overflow-hidden">
              <div className="h-full bg-gradient-to-r from-[#22D3EE] to-[#00FFFF] w-[80%] shadow-[0_0_10px_rgba(34,211,238,0.4)]" />
            </div>
            <div className="flex justify-between text-[10px] text-[#666]">
              <span>-60dB</span><span>-40</span><span>-30</span><span>-18dB</span><span>0 dB</span>
            </div>
          </div>
        </div>
      </div>
    </Card>
  );
}

function OverlaysPreview() {
  return (
    <Card className="h-full">
      <h3 className="text-sm font-bold text-[#CCFF00] mb-4">Overlays</h3>
      <div className="space-y-3">
        {[
          { name: 'TGK LIVE Banner', pos: 'Active', color: 'text-[#CCFF00]' },
          { name: 'Channel Watermark', pos: 'Top-Right', color: 'text-[#94A3B8]' },
          { name: 'Live Subscriber Alert', pos: 'Bottom-Center', color: 'text-[#94A3B8]' },
        ].map((item) => (
          <div key={item.name} className="flex items-center justify-between p-3 rounded-xl border border-[#262940] bg-[#11131E]/50">
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] font-bold">
                OV
              </div>
              <div>
                <div className="text-xs font-bold">{item.name}</div>
                <div className="text-[10px] text-[#666]">{item.pos}</div>
              </div>
            </div>
            <div className="flex gap-1">
              <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#10B981] text-[#94A3B8] flex items-center justify-center"><svg width="14" height="14" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="10" /><path d="M9 12l2 2 4-4" /></svg></button>
              <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#7C3AED] text-[#94A3B8] flex items-center justify-center"><svg width="14" height="14" fill="none" stroke="currentColor" strokeWidth="2"><rect x="3" y="3" width="18" height="18" rx="2" ry="2" /><path d="M8.5 8.5h7v7" /></svg></button>
              <button className="w-6 h-6 rounded border border-[#EF4444]/40 hover:border-[#EF4444] text-[#EF4444] flex items-center justify-center"><svg width="14" height="14" fill="none" stroke="currentColor" strokeWidth="2"><polyline points="3 6 5 12 21 12" /><polyline points="19 18 21 22 23 18" /><polyline points="21 6 21 12 21 18" /></svg></button>
            </div>
          </div>
        ))}
      </div>
    </Card>
  );
}

function ScenesPreview() {
  return (
    <Card className="h-full">
      <h3 className="text-sm font-bold text-[#CCFF00] mb-4">Scenes</h3>
      <div className="space-y-3">
        {['Gaming Main', 'BRB Screen', 'Intro Sequence', 'Outro Screen'].map((scene, i) => (
          <div key={scene} className="flex items-center justify-between p-3 rounded-xl border border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40 cursor-pointer transition-colors">
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] font-bold">{i + 1}</div>
              <div className="text-xs font-bold">{scene}</div>
            </div>
            <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#94A3B8]"><path d="M5 12h14M12 5l7 7-7 7" /></svg>
          </div>
        ))}
      </div>
    </Card>
  );
}

function DualLayoutPreview() {
  return (
    <Card className="h-full">
      <h3 className="text-sm font-bold text-[#CCFF00] mb-4">Dual Layout</h3>
      <div className="space-y-3">
        {[
          { name: 'Blurred Fill', selected: true },
          { name: 'Top-Bottom Split', selected: false },
          { name: 'Corner PIP', selected: false },
          { name: 'Full Stretch', selected: false },
        ].map((item) => (
          <button
            key={item.name}
            onClick={() => {}}
            className={`flex items-center gap-3 p-3 rounded-xl border transition-colors ${
              item.selected
                ? 'bg-[#CCFF00]/20 border-[#CCFF00] shadow-[0_0_15px_rgba(204,255,0,0.3)]'
                : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/50'
            }`}
          >
            <div className="w-10 h-10 rounded border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] font-bold">
              {item.selected ? '✓' : '□'}
            </div>
            <div className="flex-1">
              <div className="text-xs font-bold">{item.name}</div>
              <div className="text-[10px] text-[#666]">Dual output layout</div>
            </div>
          </button>
        ))}
      </div>
      <div className="mt-4 pt-4 border-t border-[#1A1D2E] space-y-2">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M4 4v5h5" /><circle cx="12" cy="12" r="3" /></svg>
            <span className="text-xs text-[#94A3B8]">Sync Overlays on Both Frames</span>
          </div>
          <div className="relative w-10 h-5">
            <input type="checkbox" checked={true} readOnly className="sr-only peer" />
            <div className="w-10 h-5 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-5 after:peer-checked:border-white" />
          </div>
        </div>
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M9 12H2m13 0v-5m-7 6h6" /></svg>
            <span className="text-xs text-[#94A3B8]">Show Safe Area Guides</span>
          </div>
          <div className="relative w-10 h-5">
            <input type="checkbox" checked={true} readOnly className="sr-only peer" />
            <div className="w-10 h-5 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-5 after:peer-checked:border-white" />
          </div>
        </div>
      </div>
    </Card>
  );
}
