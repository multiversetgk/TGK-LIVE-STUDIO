import React from 'react';
import { Save, ArrowRight } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface DualLayoutProps {
  onBack: () => void;
}

export function DualLayout({ onBack }: DualLayoutProps) {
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
          <div className="flex flex-col">
            <h1 className="text-2xl font-extrabold tracking-tight">Dual Layout Editor</h1>
            <TGKLogo variant="wordmark" size="xs" />
          </div>
          <Button variant="primary" size="sm" className="shadow-[0_0_20px_rgba(204,255,0,0.4)]">
            <Save size={16} /> Save
          </Button>
        </div>

        {/* Orientation Labels */}
        <div className="flex justify-between mb-4">
          <div className="flex items-center gap-2">
            <span className="w-2 h-2 rounded-full bg-[#EF4444]" />
            <span className="text-xs font-bold text-[#94A3B8]">Portrait 9:16 (Shorts Live)</span>
          </div>
          <div className="flex items-center gap-2">
            <span className="w-2 h-2 rounded-full bg-[#22D3EE]" />
            <span className="text-xs font-bold text-[#94A3B8]">Landscape 16:9 (Standard)</span>
          </div>
        </div>

        {/* Layout Canvas */}
        <div className="grid grid-cols-2 gap-6 mb-8">
          {/* Portrait */}
          <div className="relative aspect-[9/16] rounded-2xl border border-[#262940] bg-[#08090F] shadow-[0_0_30px_rgba(0,0,0,0.8)] overflow-hidden group">
            <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
            <div className="absolute inset-0 flex flex-col items-center justify-center">
              <div className="w-20 h-12 rounded-lg border border-[#22D3EE]/50 bg-[#08090F] flex items-center justify-center text-[10px] text-[#22D3EE] mb-3">Facecam</div>
              <div className="w-full h-full bg-[#050508] flex items-center justify-center text-[#666] text-[10px]">Portrait Gameplay</div>
            </div>
            <div className="absolute inset-0 border border-[#CCFF00]/30 rounded-2xl pointer-events-none" />
            <div className="absolute top-4 left-4 text-[10px] text-[#666] font-mono">9:16 • 1080×1920</div>
          </div>

          {/* Landscape */}
          <div className="relative aspect-[16/9] rounded-2xl border border-[#262940] bg-[#08090F] shadow-[0_0_30px_rgba(0,0,0,0.8)] overflow-hidden group">
            <div className="absolute inset-0 opacity-20 bg-[url('https://www.transparenttextures.com/patterns/stardust.png')]" />
            <div className="absolute inset-0 flex items-center justify-center">
              <div className="w-24 h-16 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center text-[10px] text-[#666] mb-4">Facecam</div>
              <div className="w-full h-full bg-[#050508] flex items-center justify-center text-[#666] text-[10px]">Landscape Gameplay</div>
            </div>
            <div className="absolute inset-0 border border-[#22D3EE]/30 rounded-2xl pointer-events-none" />
            <div className="absolute top-4 left-4 text-[10px] text-[#666] font-mono">16:9 • 1920×1080</div>
          </div>
        </div>

        {/* Layout Presets */}
        <Card>
          <div className="flex items-center gap-2 mb-6">
            <svg width="20" height="20" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#94A3B8]"><path d="M12 2L2 7l10 5 10-5-10-5z" /><path d="M2 17l10 5 10-5" /><path d="M2 12l10 5 10-5" /></svg>
            <h2 className="text-lg font-bold">Layout Presets</h2>
          </div>
          <div className="grid grid-cols-4 gap-4">
            {[
              { name: 'Blurred Fill', selected: true, icon: <div className="w-8 h-8 rounded bg-gradient-to-br from-[#22D3EE] to-[#CCFF00]" /> },
              { name: 'Top-Bottom Split', selected: false, icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F] flex items-center justify-center"><span className="text-[10px]">═</span></div> },
              { name: 'Corner PIP', selected: false, icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F] relative"><div className="absolute -right-1 -bottom-1 w-4 h-4 bg-[#CCFF00]" /></div> },
              { name: 'Full Stretch', selected: false, icon: <div className="w-8 h-8 border-2 border-[#22D3EE]/50 bg-[#08090F]"><div className="absolute inset-1 border-2 border-[#CCFF00]/50" /></div> },
            ].map((item) => (
              <button
                key={item.name}
                className={`flex flex-col items-center gap-3 p-4 rounded-xl border transition-all duration-200 ${
                  item.selected
                    ? 'bg-[#CCFF00]/20 border-[#CCFF00] shadow-[0_0_20px_rgba(204,255,0,0.25)]'
                    : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40'
                }`}
              >
                <div className="w-12 h-12 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center">
                  {item.icon}
                </div>
                <span className="text-xs font-bold text-center">{item.name}</span>
              </button>
            ))}
          </div>

          <div className="mt-6 pt-6 border-t border-[#1A1D2E] space-y-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <svg width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M4 4v5m0 5h5m-9-5h3m3 3H2m11-2v3m0 0v-3m0 13v-6m0 6l3-3m-3 3l3 3" /></svg>
                <span className="text-sm font-bold">Sync Overlays on Both Frames</span>
              </div>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
            </div>
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <svg width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#CCFF00]"><path d="M21 12a9 9 0 01-9 9m9-9a9 9 0 00-9-9m9 9H3m9 9a9 9 0 01-9-9m9 9c1.657 0 3-1.343 3-9m0 18c-1.657 0-3-1.343-3-9m0 9a9 9 0 019-9" /></svg>
                <span className="text-sm font-bold">Show Safe Area Guides</span>
              </div>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
            </div>
          </div>
        </Card>

        <div className="mt-4 text-xs text-[#666] text-center">
          Simultaneous dual output streams to both Portrait & Landscape destinations.
        </div>
      </div>
    </div>
  );
}
