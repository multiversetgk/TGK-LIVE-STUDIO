import React from 'react';
import { BarChart2, Monitor, Users, Wifi, Cpu, Thermometer, ShieldCheck, MessageSquare, Pin, MicOff, MoreVertical, Play, ArrowRight } from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { TGK_COLORS } from '../theme';

interface StreamHealthChatProps {
  onBack: () => void;
}

export function StreamHealthChat({ onBack }: StreamHealthChatProps) {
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
            <h1 className="text-2xl font-extrabold tracking-tight">Stream Health & Chat</h1>
          </div>
          <span className="px-3 py-1 rounded-full border border-[#10B981]/40 bg-[#064E3B]/50 text-[#10B981] text-xs font-bold flex items-center gap-1">
            <ShieldCheck size={14} /> Excellent
          </span>
        </div>

        {/* Bitrate & Performance */}
        <Card className="mb-6">
          <div className="flex items-center justify-between mb-4">
            <div className="flex items-center gap-2">
              <BarChart2 className="h-5 w-5 text-[#22D3EE]" />
              <h2 className="text-lg font-bold">Bitrate & Performance</h2>
            </div>
            <span className="text-[#CCFF00] font-bold text-sm">6.0 Mbps • 60 fps • 0.1% Drop</span>
          </div>

          <div className="h-32 w-full rounded-xl border border-[#262940] bg-[#08090F] mb-4 relative overflow-hidden">
            <div className="absolute inset-0 opacity-10 bg-[url('https://www.transparenttextures.com/patterns/geometry.png')]" />
            <div className="absolute inset-0 flex items-end">
              <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[40%] animate-pulse" />
              <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[60%] animate-pulse" />
              <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[35%] animate-pulse" />
              <div className="w-1/4 bg-gradient-to-b from-[#22D3EE] to-[#CCFF00] h-[55%] animate-pulse" />
            </div>
            <div className="absolute bottom-0 left-0 right-0 flex justify-between px-4 pb-2">
              <div className="w-1/4" />
              <div className="w-1/4" />
              <div className="w-1/4" />
              <div className="w-1/4" />
            </div>
          </div>

          <div className="grid grid-cols-3 gap-4 text-xs">
            <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
              <Cpu className="h-4 w-4 text-[#94A3B8]" />
              <span className="font-bold">CPU 42%</span>
            </div>
            <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
              <Thermometer className="h-4 w-4 text-[#94A3B8]" />
              <span className="font-bold">Temp 38°C</span>
            </div>
            <div className="flex items-center gap-2 px-3 py-2 rounded-xl border border-[#262940] bg-[#11131E]">
              <Wifi className="h-4 w-4 text-[#94A3B8]" />
              <span className="font-bold">RTT 24 ms</span>
            </div>
          </div>
        </Card>

        {/* Live Channels Status */}
        <Card className="mb-6">
          <div className="flex items-center gap-2 mb-4">
            <Monitor className="h-5 w-5 text-[#22D3EE]" />
            <h2 className="text-lg font-bold">Live Channels Status</h2>
          </div>
          <div className="space-y-3">
            {[
              { name: 'YouTube 1 (@tgkretrolive)', viewers: '1,240 viewers', bitrate: '3.2 Mbps', color: 'text-[#FF0000]' },
              { name: 'YouTube 2 (@pammunes)', viewers: '640 viewers', bitrate: '3.2 Mbps', color: 'text-[#FF0000]' },
              { name: 'Facebook Live', viewers: '210 viewers', bitrate: '3.2 Mbps', color: 'text-[#1877F2]' },
            ].map((ch) => (
              <div key={ch.name} className="flex items-center justify-between p-3 rounded-xl border border-[#262940] bg-[#11131E]/50">
                <div className="flex items-center gap-3">
                  <div className="w-2 h-2 rounded-full bg-[#10B981]" />
                  <div className="w-8 h-8 rounded border border-[#262940] flex items-center justify-center text-[10px] font-bold">
                    <span className={ch.color}>{ch.name.includes('YouTube') ? 'YT' : 'FB'}</span>
                  </div>
                  <div>
                    <div className="text-sm font-bold">{ch.name}</div>
                    <div className="text-[10px] text-[#10B981] font-bold">Healthy • {ch.bitrate}</div>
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

        {/* Unified Chat Moderation */}
        <Card className="mb-6">
          <div className="flex items-center justify-between mb-4">
            <div className="flex items-center gap-2">
              <MessageSquare className="h-5 w-5 text-[#22D3EE]" />
              <h2 className="text-lg font-bold">Unified Chat Moderation</h2>
            </div>
            <div className="flex items-center gap-2">
              <span className="text-[#94A3B8] text-xs">Slow Mode</span>
              <div className="relative w-14 h-7">
                <input type="checkbox" checked readOnly className="sr-only peer" />
                <div className="w-14 h-7 rounded-full border border-[#262940] bg-[#08090F] peer-checked:border-[#CCFF00] peer-checked:bg-[#CCFF00] after:absolute after:left-[2px] after:top-[2px] after:w-3 after:h-3 after:rounded-full after:bg-white after:transition-all after:peer-checked:translate-x-[17px] after:peer-checked:border-white" />
              </div>
              <span className="px-2 py-0.5 rounded border border-[#CCFF00] text-[#CCFF00] text-[10px] font-bold">ON</span>
              <span className="px-2 py-0.5 rounded border border-[#262940] text-[#94A3B8] text-[10px]">5s</span>
            </div>
          </div>
          <div className="space-y-3">
            {[
              { user: 'Rahul_Retro', msg: 'Bro that jump was insane! 🔥', platform: 'YT', color: 'text-[#FF0000]' },
              { user: 'PixelMaster', msg: 'No-death run incoming??', platform: 'YT', color: 'text-[#FF0000]' },
              { user: 'GamerHub', msg: 'This strategy works so well!', platform: 'FB', color: 'text-[#1877F2]' },
            ].map((chat) => (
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
                  <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#EF4444] text-[#94A3B8] flex items-center justify-center"><MicOff size={14} /></button>
                  <button className="w-6 h-6 rounded border border-[#262940] hover:border-[#7C3AED] text-[#94A3B8] flex items-center justify-center"><MoreVertical size={14} /></button>
                </div>
              </div>
            ))}
          </div>
          <div className="mt-3 text-[10px] text-[#666] flex gap-2">
            <span>All Chats</span><span>•</span><span className="text-[#94A3B8] font-bold">Auto-Moderator Active</span>
          </div>
        </Card>

        <div className="pt-4">
          <Button variant="primary" size="lg" className="w-full shadow-[0_0_25px_rgba(204,255,0,0.5)]">
            <Play size={20} /> Manage Broadcast & Chat
          </Button>
        </div>
      </div>
    </div>
  );
}
