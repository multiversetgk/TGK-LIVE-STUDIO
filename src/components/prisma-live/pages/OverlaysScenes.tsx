import React, { useState } from 'react';
import { Play, Trash2, Eye, Lock, Maximize2, ArrowRight } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { Input } from '../ui/Input';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface OverlayItem {
  id: string;
  name: string;
  position: string;
  active: boolean;
  thumbnail: string;
}

interface OverlaysScenesProps {
  onBack: () => void;
}

export function OverlaysScenes({ onBack }: OverlaysScenesProps) {
  const [activeTab, setActiveTab] = useState<'OVERLAYS' | 'SCENES' | 'DUAL'>('OVERLAYS');
  const [overlays, setOverlays] = useState<OverlayItem[]>([
    { id: '1', name: 'TGK LIVE Banner', position: 'Active', active: true, thumbnail: 'TGK LIVE' },
    { id: '2', name: 'Channel Watermark', position: 'Top-Right', active: true, thumbnail: 'TGK' },
    { id: '3', name: 'Live Subscriber Alert', position: 'Bottom-Center', active: true, thumbnail: 'SUB' },
  ]);

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] p-6">
      <div className="max-w-6xl mx-auto">
        {/* Header */}
        <div className="flex items-center justify-between mb-6">
          <button
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
            onClick={onBack}
          >
            <ArrowRight size={18} className="rotate-180" />
          </button>
          <h1 className="text-2xl font-extrabold tracking-tight">Overlays & Scenes</h1>
          <div className="px-3 py-1 rounded-full border border-[#7C3AED]/40 bg-[#1A162C] text-[#CCFF00] text-xs font-bold">
            <TGKLogo variant="badge" size="xs" />
          </div>
        </div>

        {/* Preview Area */}
        <div className="mb-6 rounded-2xl border border-[#262940] bg-[#08090F] aspect-video relative overflow-hidden group">
          <div className="absolute inset-0 opacity-30 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
          {/* Game Scene Placeholder */}
          <div className="absolute inset-0 flex items-center justify-center text-[#666] text-xs">
            Game Preview Canvas
          </div>
          {/* Overlay Preview */}
          <div className="absolute top-4 left-1/4 -translate-x-1/2 w-48 h-12 border-2 border-[#CCFF00] bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] flex items-center justify-center text-[16px] font-extrabold tracking-tight text-[#08090F] shadow-[0_0_20px_rgba(204,255,0,0.5)]">
            TGK LIVE
          </div>
          {/* Facecam Preview */}
          <div className="absolute top-4 right-4 w-24 h-16 rounded-xl border border-[#262940] bg-[#08090F] overflow-hidden">
            <div className="w-full h-full bg-[#08090F] flex items-center justify-center text-[#666] text-[10px]">Facecam</div>
            <div className="absolute top-1 left-1 px-1 py-0.5 rounded bg-[#08090F]/90 text-[10px] font-bold text-[#94A3B8] border border-[#262940]">TKG CAM</div>
          </div>
          {/* Transform Handles */}
          <div className="absolute top-4 left-1/4 -translate-x-1/2 w-48 h-12 border border-[#CCFF00]/50 dashed pointer-events-none" />
        </div>

        {/* Tabs */}
        <div className="flex gap-1 mb-6 border-b border-[#1E2136] pb-2">
          {[
            { id: 'OVERLAYS', label: 'Overlays' },
            { id: 'SCENES', label: 'Scenes' },
            { id: 'DUAL', label: 'Dual Layout' },
          ].map((tab) => (
            <button
              key={tab.id}
              onClick={() => setActiveTab(tab.id as 'OVERLAYS' | 'SCENES' | 'DUAL')}
              className={`px-4 py-2 mb-[-2px] border-b-2 text-xs font-bold transition-all ${
                activeTab === tab.id
                  ? 'border-[#CCFF00] text-[#CCFF00] bg-[#CCFF00]/10'
                  : 'border-transparent text-[#94A3B8] hover:text-white'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        {/* Quick Add */}
        <div className="mb-6">
          <div className="text-[#94A3B8] text-xs font-bold mb-3 uppercase tracking-wider">Quick Add</div>
          <div className="flex gap-3">
            {['+ Logo', '+ Text', '+ Alert', '+ Score'].map((item) => (
              <button key={item} className="px-5 py-2 rounded-xl border border-[#262940] bg-[#11131E]/50 text-[#94A3B8] text-sm font-medium hover:border-[#CCFF00] hover:text-[#CCFF00] transition-colors">
                {item}
              </button>
            ))}
          </div>
        </div>

        {/* Layers List */}
        <Card>
          <div className="flex items-center justify-between mb-4">
            <div className="text-[#94A3B8] text-xs font-bold uppercase tracking-wider">Layers ({overlays.length})</div>
          </div>
          <div className="space-y-2">
            {overlays.map((overlay) => (
              <div
                key={overlay.id}
                className={`flex items-center justify-between p-4 rounded-xl border transition-all duration-200 ${
                  overlay.active
                    ? 'bg-gradient-to-r from-[#CCFF00]/20 to-transparent border-[#CCFF00] ring-1 ring-[#CCFF00]/50 shadow-[0_0_20px_rgba(204,255,0,0.15)]'
                    : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40'
                }`}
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
                  <button className="w-8 h-8 rounded border border-[#EF4444]/40 hover:border-[#EF4444] text-[#EF4444] flex items-center justify-center transition-colors">
                    <Trash2 size={16} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        </Card>
      </div>
    </div>
  );
}
