import React, { useState } from 'react';
import { Play, Scissors, Share2, MoreVertical, Folder, Home, Film, Image, User, Trash2, ArrowRight } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { TGK_COLORS } from '../theme';

interface StudioLibraryProps {
  onBack: () => void;
}

export function StudioLibrary({ onBack }: StudioLibraryProps) {
  const [activeTab, setActiveTab] = useState<'RECORDINGS' | 'OVERLAYS' | 'STORAGE'>('RECORDINGS');

  const recordings = [
    {
      id: '1',
      title: 'Shadow of the Ninja 1.5x Live',
      thumb: '🎮',
      resolution: '1080p60',
      size: '4.2 GB',
      date: 'Dec 15, 2026 • 20:15',
      duration: '01:45:20',
    },
    {
      id: '2',
      title: 'Blaster Master Full Run',
      thumb: '🚗',
      resolution: '1080p60',
      size: '3.8 GB',
      date: 'Dec 12, 2026 • 19:30',
      duration: '02:12:45',
    },
    {
      id: '3',
      title: 'Retro Intro Overlay Pack',
      thumb: '🎨',
      resolution: '12 Assets',
      size: '640 MB',
      date: 'Dec 10, 2026 • 14:15',
      duration: '',
    },
  ];

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] p-6">
      <div className="max-w-4xl mx-auto">
        {/* Header */}
        <div className="flex items-center justify-between mb-6">
          <button
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
            onClick={onBack}
          >
            <ArrowRight size={18} className="rotate-180" />
          </button>
          <div>
            <h1 className="text-2xl font-extrabold tracking-tight">Studio Library</h1>
          </div>
          <div className="px-4 py-2 rounded-full border border-[#7C3AED]/40 bg-[#1A162C] text-[#CCFF00] text-xs font-bold flex items-center gap-2">
            <svg width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" className="text-[#94A3B8]"><circle cx="12" cy="12" r="10" /><path d="M9 12l2 2 4-4" /></svg>
            TGK KING
          </div>
        </div>

        {/* Tabs */}
        <div className="flex gap-2 mb-6">
          {[
            { id: 'RECORDINGS', label: 'Recordings', icon: Film },
            { id: 'OVERLAYS', label: 'Overlays & Clips', icon: Image },
            { id: 'STORAGE', label: 'Storage', icon: Folder },
          ].map((tab) => (
            <button
              key={tab.id}
              onClick={() => setActiveTab(tab.id as 'RECORDINGS' | 'OVERLAYS' | 'STORAGE')}
              className={`px-5 py-3 rounded-2xl font-bold transition-all ${
                activeTab === tab.id
                  ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_20px_rgba(204,255,0,0.4)]'
                  : 'text-[#94A3B8] hover:text-white border-transparent'
              }`}
            >
              {tab.icon ? <tab.icon size={18} className="mr-2" /> : null}
              {tab.label}
            </button>
          ))}
        </div>

        {/* Storage Card */}
        {activeTab === 'RECORDINGS' && (
          <Card className="mb-6">
            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-3">
                <Folder className="h-5 w-5 text-[#22D3EE]" />
                <h2 className="text-lg font-bold">Local Storage • 14.6 GB Used</h2>
              </div>
              <Button variant="outline" size="sm">
                Clean Cache
              </Button>
            </div>
            <div className="h-2 w-full rounded-full bg-[#262940] overflow-hidden mb-2">
              <div className="h-full bg-gradient-to-r from-[#22D3EE] to-[#CCFF00] w-[11%] shadow-[0_0_10px_rgba(204,255,0,0.4)]" />
            </div>
            <div className="text-xs text-[#94A3B8]">113.4 GB Free</div>
          </Card>
        )}

        {/* Recent Recordings */}
        <div className="mb-8">
          <div className="text-[#94A3B8] text-xs font-bold mb-4 uppercase tracking-wider">
            Recent Recordings ({recordings.length})
          </div>
          <div className="space-y-3">
            {recordings.map((rec) => (
              <div
                key={rec.id}
                className="flex items-center justify-between p-4 rounded-xl border border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40 transition-colors group"
              >
                <div className="flex items-center gap-4">
                  <div className="relative">
                    <div className="w-24 h-16 rounded-xl border border-[#262940] bg-[#08090F] flex items-center justify-center overflow-hidden">
                      <span className="text-3xl">{rec.thumb}</span>
                    </div>
                    <div className="absolute bottom-1 right-1 bg-[#08090F] px-1.5 py-0.5 rounded text-[10px] font-bold border border-[#262940]">
                      {rec.duration}
                    </div>
                    <button className="absolute inset-0 bg-black/40 flex items-center justify-center opacity-0 group-hover:opacity-100 transition-opacity">
                      <Play className="w-8 h-8 text-[#CCFF00] ml-1" />
                    </button>
                  </div>
                  <div>
                    <div className="text-sm font-bold">{rec.title}</div>
                    <div className="text-[10px] text-[#666]">{rec.resolution} • {rec.size}</div>
                    <div className="text-[10px] text-[#666]">{rec.date}</div>
                  </div>
                </div>
                <div className="flex gap-2">
                  <Button variant="outline" size="sm" className="flex-1">
                    <Scissors size={16} /> Clip
                  </Button>
                  <Button variant="outline" size="sm" className="flex-1">
                    <Share2 size={16} /> Share
                  </Button>
                  <button className="w-10 h-10 rounded border border-[#262940] hover:border-[#EF4444] text-[#94A3B8] flex items-center justify-center transition-colors">
                    <MoreVertical size={16} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>

        {/* Bottom Nav */}
        <div className="fixed bottom-6 left-1/2 -translate-x-1/2 flex gap-3">
          {[
            { id: 'home', label: 'Home', icon: Home, active: false },
            { id: 'scenes', label: 'Scenes', icon: Film, active: false },
            { id: 'media', label: 'Media', icon: Image, active: true },
            { id: 'profile', label: 'Profile', icon: User, active: false },
          ].map((item) => (
            <button
              key={item.id}
              className={`w-12 h-12 rounded-2xl border transition-all duration-200 flex flex-col items-center justify-center gap-1 ${
                item.active
                  ? 'bg-[#CCFF00] text-[#08090F] shadow-[0_0_15px_rgba(204,255,0,0.5)] border-[#CCFF00]'
                  : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/50 text-[#94A3B8]'
              }`}
            >
              {item.icon ? <item.icon size={20} /> : null}
              <span className="text-[10px] font-bold">{item.label}</span>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
