import React from 'react';
import { CheckCircle2, Clock, Users, TrendingUp, Wifi, Play, Youtube, Facebook, ArrowRight } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface StreamEndedProps {
  onBack: () => void;
}

export function StreamEnded({ onBack }: StreamEndedProps) {
  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] p-6">
      <div className="max-w-2xl mx-auto">
        {/* Header */}
        <div className="text-center mb-10">
          <div className="w-16 h-16 rounded-full border-4 border-[#10B981] flex items-center justify-center mx-auto mb-4 shadow-[0_0_30px_rgba(16,185,129,0.4)]">
            <CheckCircle2 size={32} className="text-[#10B981]" />
          </div>
          <h1 className="text-3xl font-extrabold tracking-tight mb-2">Stream Ended</h1>
          <p className="text-[#94A3B8] text-sm flex items-center justify-center gap-2">
            <TGKLogo variant="wordmark" size="xs" />
            <span>• Multi-Stream Completed</span>
          </p>
          <p className="text-[#94A3B8] text-xs mt-1">Streamed on Dec 15, 2026 • 20:15 - 22:00</p>
        </div>

        {/* Metrics Grid */}
        <div className="grid grid-cols-2 gap-4 mb-8">
          <Card>
            <div className="flex items-center gap-2 mb-2">
              <Clock className="h-4 w-4 text-[#22D3EE]" />
              <span className="text-[#94A3B8] text-xs">Duration</span>
            </div>
            <div className="text-2xl font-bold">01:45:20</div>
          </Card>
          <Card>
            <div className="flex items-center gap-2 mb-2">
              <Users className="h-4 w-4 text-[#22D3EE]" />
              <span className="text-[#94A3B8] text-xs">Peak Viewers</span>
            </div>
            <div className="text-2xl font-bold">2,090</div>
          </Card>
          <Card>
            <div className="flex items-center gap-2 mb-2">
              <TrendingUp className="h-4 w-4 text-[#CCFF00]" />
              <span className="text-[#94A3B8] text-xs">Total Views</span>
            </div>
            <div className="text-2xl font-bold">14.8K</div>
          </Card>
          <Card>
            <div className="flex items-center gap-2 mb-2">
              <Wifi className="h-4 w-4 text-[#22D3EE]" />
              <span className="text-[#94A3B8] text-xs">Avg Bitrate</span>
            </div>
            <div className="text-2xl font-bold">5.9 Mbps</div>
          </Card>
        </div>

        {/* Platform Breakdown */}
        <Card className="mb-8">
          <div className="flex items-center gap-2 mb-4">
            <TrendingUp className="h-5 w-5 text-[#CCFF00]" />
            <h2 className="text-lg font-bold">Platform Breakdown</h2>
          </div>
          <div className="space-y-3">
            {[
              { name: 'YouTube Account 1 (@tgkretrolive)', viewers: '1,145 viewers', icon: Youtube, color: 'text-[#FF0000]' },
              { name: 'YouTube Account 2 (@pammunes)', viewers: '620 viewers', icon: Youtube, color: 'text-[#FF0000]' },
              { name: 'Facebook Live', viewers: '325 viewers', icon: Facebook, color: 'text-[#1877F2]' },
            ].map((p) => (
              <div key={p.name} className="flex items-center justify-between p-3 rounded-xl border border-[#262940] bg-[#11131E]/50">
                <div className="flex items-center gap-3">
                  <div className="w-8 h-8 rounded border border-[#262940] flex items-center justify-center text-[10px] font-bold">
                    <p.icon size={14} className={p.color} />
                  </div>
                  <span className="text-sm font-bold">{p.name}</span>
                </div>
                <span className="text-[#94A3B8] font-mono text-sm">{p.viewers}</span>
              </div>
            ))}
          </div>
        </Card>

        {/* Local Recording */}
        <Card className="mb-8">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <Play className="h-5 w-5 text-[#22D3EE]" />
              <div>
                <div className="text-sm font-bold">Local Recording Saved</div>
                <div className="text-[10px] text-[#666]">1080p60 MP4 (4.2 GB)</div>
              </div>
            </div>
            <button className="w-10 h-10 rounded-full border border-[#262940] bg-[#08090F] flex items-center justify-center text-[#CCFF00] hover:bg-[#CCFF00] hover:text-[#08090F] transition-colors">
              <Play size={16} />
            </button>
          </div>
        </Card>

        {/* Actions */}
        <div className="space-y-3">
          <Button variant="primary" size="lg" className="w-full shadow-[0_0_25px_rgba(204,255,0,0.5)]" onClick={onBack}>
            <ArrowRight size={20} /> Back to Home
          </Button>
          <Button variant="outline" size="lg" className="w-full">
            Save Highlight Clip
          </Button>
        </div>
      </div>
    </div>
  );
}
