import React from 'react';
import {
  BarChart3,
  ClipboardCheck,
  Gauge,
  Layers,
  LayoutGrid,
  MessageSquare,
  Mic,
  Settings,
  Share2,
  Sliders,
  Smartphone,
  Sparkles,
} from 'lucide-react';
import { ProfileSubSectionId, StudioSubToolId } from '../../studio/broadcastPrep';

export const StudioHubBar: React.FC<{
  activeTool: StudioSubToolId;
  onSelectTool: (tool: StudioSubToolId) => void;
}> = ({ activeTool, onSelectTool }) => {
  const tools: Array<{
    id: StudioSubToolId;
    label: string;
    icon: React.ComponentType<{ className?: string }>;
  }> = [
    { id: 'scenes', label: 'Scenes', icon: LayoutGrid },
    { id: 'overlays', label: 'Overlays', icon: Layers },
    { id: 'vtuber', label: 'VTuber & FX', icon: Sparkles },
    { id: 'audio', label: 'Audio Mixer', icon: Mic },
    { id: 'video', label: 'Video & Optics', icon: Sliders },
    { id: 'multistream', label: 'Destinations', icon: Share2 },
    { id: 'chat', label: 'Chat', icon: MessageSquare },
  ];

  return (
    <div className="mb-5 flex flex-wrap items-center gap-1.5 rounded-2xl border border-[#23263A] bg-[#11131E] p-1.5">
      {tools.map((t) => {
        const Icon = t.icon;
        const active = activeTool === t.id;
        return (
          <button
            key={t.id}
            type="button"
            onClick={() => onSelectTool(t.id)}
            className={`inline-flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-bold whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
              active
                ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                : 'text-[#94A3B8] hover:bg-[#191C2C] hover:text-white'
            }`}
          >
            <Icon className="h-3.5 w-3.5" />
            <span>{t.label}</span>
          </button>
        );
      })}
    </div>
  );
};

export const ProfileHubBar: React.FC<{
  activeSection: ProfileSubSectionId;
  onSelectSection: (section: ProfileSubSectionId) => void;
}> = ({ activeSection, onSelectSection }) => {
  const sections: Array<{
    id: ProfileSubSectionId;
    label: string;
    icon: React.ComponentType<{ className?: string }>;
  }> = [
    { id: 'overview', label: 'Creator Profile', icon: Sparkles },
    { id: 'compatibility', label: 'Device Compatibility', icon: Smartphone },
    { id: 'performance', label: 'Performance Engine', icon: Gauge },
    { id: 'qa', label: 'QA & Feature Status', icon: ClipboardCheck },
    { id: 'analytics', label: 'Stream Analytics', icon: BarChart3 },
    { id: 'settings', label: 'Settings & Permissions', icon: Settings },
  ];

  return (
    <div className="mb-5 flex flex-wrap items-center gap-1.5 rounded-2xl border border-[#23263A] bg-[#11131E] p-1.5">
      {sections.map((s) => {
        const Icon = s.icon;
        const active = activeSection === s.id;
        return (
          <button
            key={s.id}
            type="button"
            onClick={() => onSelectSection(s.id)}
            className={`inline-flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-bold whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
              active
                ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                : 'text-[#94A3B8] hover:bg-[#191C2C] hover:text-white'
            }`}
          >
            <Icon className="h-3.5 w-3.5" />
            <span>{s.label}</span>
          </button>
        );
      })}
    </div>
  );
};
