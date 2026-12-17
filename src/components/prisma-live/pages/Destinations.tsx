import React, { useState } from 'react';
import {
  Play,
  Link,
  Globe,
  Rss,
  Edit2,
  Trash2,
  ArrowRight,
  CheckCircle2,
  Youtube,
  Facebook,
  Wifi,
} from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { Toggle } from '../ui/Toggle';
import { Input } from '../ui/Input';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface Destination {
  id: string;
  name: string;
  handle: string;
  platform: 'YOUTUBE' | 'FACEBOOK' | 'RTMP';
  connected: boolean;
  selected: boolean;
}

interface DestinationsProps {
  onApply: () => void;
  onBack: () => void;
}

export function Destinations({ onApply, onBack }: DestinationsProps) {
  const [destinations, setDestinations] = useState<Destination[]>([
    { id: '1', name: 'YouTube Account 1', handle: '@tgkretrolive', platform: 'YOUTUBE', connected: true, selected: true },
    { id: '2', name: 'YouTube Account 2', handle: '@pammunes', platform: 'YOUTUBE', connected: true, selected: true },
    { id: '3', name: 'Facebook Live', handle: 'TGK Gaming Page', platform: 'FACEBOOK', connected: true, selected: true },
    { id: '4', name: 'Custom RTMP', handle: 'Render Netplay Relay', platform: 'RTMP', connected: true, selected: false },
  ]);
  const [streamTitle, setStreamTitle] = useState('TGK LIVE | Shadow of the Ninja NES No-Death Run');
  const [description, setDescription] = useState('Speedrunning classic NES games live! 1.5x speed run...');
  const [category, setCategory] = useState('Gaming');
  const [privacy, setPrivacy] = useState('Public');
  const [quality, setQuality] = useState('1080p60');

  const platformIcon = (platform: string) => {
    switch (platform) {
      case 'YOUTUBE': return <Youtube className="w-5 h-5 text-[#FF0000]" />;
      case 'FACEBOOK': return <Facebook className="w-5 h-5 text-[#1877F2]" />;
      case 'RTMP': return <Wifi className="w-5 h-5 text-[#94A3B8]" />;
      default: return <Link className="w-5 h-5 text-[#94A3B8]" />;
    }
  };

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] p-6">
      <div className="max-w-2xl mx-auto">
        {/* Header */}
        <div className="flex items-center justify-between mb-6">
          <button
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
            onClick={onBack}
          >
            <ArrowRight size={18} className="rotate-180" />
          </button>
          <div>
            <h1 className="text-2xl font-extrabold tracking-tight">Destinations</h1>
            <p className="text-[#94A3B8] text-sm">Multi-stream simultaneously to all active channels.</p>
          </div>
          <Button variant="primary" size="sm" className="shadow-[0_0_20px_rgba(204,255,0,0.4)]">
            <Play size={16} /> Add RTMP
          </Button>
        </div>

        {/* Destinations List */}
        <Card className="mb-6">
          <div className="space-y-3">
            {destinations.map((dest) => (
              <div key={dest.id} className="flex items-center justify-between p-4 rounded-xl border border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/40 transition-colors">
                <div className="flex items-center gap-4">
                  <div className="w-10 h-10 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center">
                    {platformIcon(dest.platform)}
                  </div>
                  <div>
                    <div className="font-bold text-[#F8FAFC]">{dest.name}</div>
                    <div className="flex items-center gap-1 text-[#94A3B8] text-xs">
                      <span>{dest.handle}</span>
                      <span className="w-2 h-2 rounded-full bg-[#10B981] animate-pulse" />
                      <span className="px-2 py-0.5 rounded-full border border-[#10B981] text-[#10B981] text-[10px]">Connected</span>
                    </div>
                  </div>
                </div>
                <Toggle checked={dest.selected} onChange={(v) => {
                  setDestinations(destinations.map(d => d.id === dest.id ? { ...d, selected: v } : d));
                }} />
              </div>
            ))}
          </div>
        </Card>

        {/* Stream Info */}
        <Card className="mb-6">
          <div className="flex items-center gap-2 mb-4">
            <Edit2 size={16} className="text-[#94A3B8]" />
            <h2 className="text-lg font-bold">Stream Info</h2>
          </div>
          <Input label="Stream Title" value={streamTitle} onChange={(e) => setStreamTitle(e.target.value)} />
          <Input label="Description" value={description} onChange={(e) => setDescription(e.target.value)} />
          <div className="flex gap-3">
            <div className="flex-1">
              <div className="text-[#94A3B8] text-xs mb-1">Category</div>
              <div className="rounded-xl border border-[#262940] bg-[#11131E] px-3 py-2 text-[#94A3B8] text-sm cursor-pointer hover:border-[#7C3AED]">{category}</div>
            </div>
            <div className="flex-1">
              <div className="text-[#94A3B8] text-xs mb-1">Privacy</div>
              <div className="rounded-xl border border-[#262940] bg-[#11131E] px-3 py-2 text-[#94A3B8] text-sm cursor-pointer hover:border-[#7C3AED]">{privacy}</div>
            </div>
            <div className="flex-1">
              <div className="text-[#94A3B8] text-xs mb-1">Quality</div>
              <div className="rounded-xl border border-[#262940] bg-[#11131E] px-3 py-2 text-[#94A3B8] text-sm cursor-pointer hover:border-[#7C3AED]">{quality}</div>
            </div>
          </div>
        </Card>

        {/* Apply Button */}
        <div className="pt-4">
          <Button variant="primary" size="lg" onClick={onApply} className="w-full shadow-[0_0_25px_rgba(204,255,0,0.5)] hover:shadow-[0_0_40px_rgba(204,255,0,0.8)]">
            Apply Channels
            <ArrowRight size={20} />
          </Button>
        </div>
      </div>
    </div>
  );
}
