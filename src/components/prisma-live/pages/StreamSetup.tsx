import React, { useState } from 'react';
import {
  Monitor,
  Camera,
  Mic,
  Wifi,
  ShieldAlert,
  Battery,
  Thermometer,
  Play,
  ChevronRight,
  CheckCircle2,
  Layers,
} from 'lucide-react';
import { Button } from '../ui/Button';
import { Card } from '../ui/Card';
import { Toggle } from '../ui/Toggle';
import { TGKLogo } from '../ui/TGKLogo';
import { TGK_COLORS } from '../theme';

interface StreamSetupProps {
  onLaunch: () => void;
  onBack: () => void;
}

export function StreamSetup({ onLaunch, onBack }: StreamSetupProps) {
  const [captureSource, setCaptureSource] = useState<'SCREEN' | 'FRONT' | 'BACK'>('SCREEN');
  const [orientation, setOrientation] = useState<'PORTRAIT' | 'LANDSCAPE' | 'DUAL'>('DUAL');
  const [healthChecked, setHealthChecked] = useState(false);

  const healthItems = [
    { label: 'Network Speed', value: '28 Mbps Upload', icon: Wifi, key: 'network' },
    { label: 'Audio Input', value: 'External Mic Ready', icon: Mic, key: 'audio' },
    { label: 'Destinations', value: '3 Channels Active', icon: Monitor, key: 'dest' },
    { label: 'Battery & Temp', value: '92% • 35°C', icon: Battery, key: 'battery' },
  ];

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] p-6">
      <div className="max-w-2xl mx-auto">
        {/* Header */}
        <div className="flex items-center justify-between mb-8">
          <button
            className="flex items-center gap-2 text-[#94A3B8] hover:text-white transition-colors"
            onClick={onBack}
          >
            <ChevronRight size={18} className="rotate-180" />
          </button>
          <h1 className="text-2xl font-extrabold tracking-tight">Stream Setup</h1>
          <div className="flex items-center gap-2 px-3 py-1 rounded-full border border-[#7C3AED]/40 bg-[#1A162C] text-[#CCFF00] text-xs font-bold">
            <TGKLogo variant="badge" size="xs" />
            <span className="w-2 h-2 rounded-full bg-[#CCFF00] animate-pulse" />
          </div>
        </div>

        {/* Capture Source */}
        <Card highlighted>
          <div className="flex items-center gap-3 mb-4">
            <Monitor className="h-5 w-5 text-[#22D3EE]" />
            <h2 className="text-lg font-bold">Capture Source</h2>
          </div>
          <div className="grid grid-cols-3 gap-3">
            {[
              { id: 'SCREEN', label: 'Screen Cast', icon: <Monitor size={20} /> },
              { id: 'FRONT', label: 'Front Cam', icon: <Camera size={20} /> },
              { id: 'BACK', label: 'Back Cam', icon: <Camera size={20} className="rotate-180" /> },
            ].map((item) => (
              <button
                key={item.id}
                onClick={() => setCaptureSource(item.id as any)}
                className={`flex flex-col items-center gap-2 p-3 rounded-2xl border transition-all duration-200 ${
                  captureSource === item.id
                    ? 'bg-[#CCFF00]/20 border-[#CCFF00] shadow-[0_0_15px_rgba(204,255,0,0.3)]'
                    : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/50'
                }`}
              >
                <div className="w-10 h-10 rounded-lg border border-[#262940] bg-[#08090F] flex items-center justify-center">
                  {item.icon}
                </div>
                <span className="text-xs font-medium text-[#94A3B8]">{item.label}</span>
              </button>
            ))}
          </div>
        </Card>

        {/* Output Orientation */}
        <Card className="mt-6">
          <div className="flex items-center gap-3 mb-4">
            <Layers className="h-5 w-5 text-[#22D3EE]" />
            <h2 className="text-lg font-bold">Output Orientation</h2>
          </div>
          <div className="grid grid-cols-3 gap-3">
            {[
              { id: 'PORTRAIT', label: 'Portrait 9:16', icon: '📱' },
              { id: 'LANDSCAPE', label: 'Landscape 16:9', icon: '🖥️' },
              { id: 'DUAL', label: 'Dual Output', icon: '🔗' },
            ].map((item) => (
              <button
                key={item.id}
                onClick={() => setOrientation(item.id as any)}
                className={`flex flex-col items-center gap-3 p-4 rounded-2xl border transition-all duration-200 ${
                  orientation === item.id
                    ? 'bg-gradient-to-br from-[#CCFF00]/20 to-[#22D3EE]/20 border-[#CCFF00] shadow-[0_0_20px_rgba(204,255,0,0.3)] ring-2 ring-[#CCFF00]/50'
                    : 'border-[#262940] bg-[#11131E]/50 hover:border-[#7C3AED]/50'
                }`}
              >
                <div className="w-16 h-20 rounded-xl border border-[#262940] bg-[#08090F] flex items-center justify-center">
                  <span className="text-2xl">{item.icon}</span>
                </div>
                <span className="text-xs font-medium text-[#94A3B8]">{item.label}</span>
              </button>
            ))}
          </div>
        </Card>

        {/* Pre-Flight Health Check */}
        <Card className="mt-6">
          <div className="flex items-center gap-3 mb-4">
            <ShieldAlert className="h-5 w-5 text-[#10B981]" />
            <h2 className="text-lg font-bold">Pre-Flight Health Check</h2>
          </div>
          <div className="space-y-3">
            {healthItems.map((item) => (
              <div key={item.key} className="flex items-center justify-between py-2 border-b border-[#1A1D2E] last:border-0">
                <div className="flex items-center gap-3">
                  <div className="w-6 h-6 rounded-full bg-[#10B981]/20 flex items-center justify-center">
                    <item.icon size={16} className="text-[#10B981]" />
                  </div>
                  <span className="text-[#94A3B8] text-sm">{item.label}</span>
                </div>
                <div className="flex items-center gap-1">
                  <span className="text-[#10B981] text-xs font-bold">{item.value}</span>
                  <CheckCircle2 size={14} className="text-[#10B981]" />
                </div>
              </div>
            ))}
            <div className="mt-3 flex items-center gap-2 text-[#10B981] text-xs font-semibold">
              <CheckCircle2 size={14} />
              All systems ready for broadcast
            </div>
          </div>
        </Card>

        {/* Launch Button */}
        <div className="mt-8">
          <Button
            variant="primary"
            size="lg"
            onClick={onLaunch}
            className="w-full flex items-center justify-center gap-2 shadow-[0_0_25px_rgba(204,255,0,0.5)] hover:shadow-[0_0_40px_rgba(204,255,0,0.8)]"
          >
            <Play size={20} /> Launch Studio HUD
            <ChevronRight size={18} />
          </Button>
        </div>
      </div>
    </div>
  );
}
