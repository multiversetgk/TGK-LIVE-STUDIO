import React, { useState } from 'react';
import {
  BatteryCharging,
  Bell,
  Bluetooth,
  Camera,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  FolderOpen,
  Layers,
  Mic,
  Monitor,
  RefreshCw,
  ShieldCheck,
  Smartphone,
} from 'lucide-react';
import {
  STUDIO_PERMISSION_SPECS,
  PermissionRuntimeState,
  StudioPermissionId,
  StudioPermissionStateMap,
  evaluateStudioPermissionReadiness,
} from '../../studio/studioPermissions';

interface StudioPermissionsPanelProps {
  permissionStates: StudioPermissionStateMap;
  onRequestPermission: (id: StudioPermissionId) => void;
  onRefreshPermissions: () => void;
  busyPermissionId?: StudioPermissionId | null;
  permissionNotice?: string | null;
  defaultExpanded?: boolean;
}

const ICON_BY_ID: Record<StudioPermissionId, React.ComponentType<{ className?: string }>> = {
  camera: Camera,
  microphone: Mic,
  screen_capture: Monitor,
  floating_overlay: Layers,
  media_storage: FolderOpen,
  notifications_foreground: Bell,
  bluetooth_audio: Bluetooth,
  battery_unrestricted: BatteryCharging,
};

function stateLabel(state: PermissionRuntimeState): { text: string; className: string } {
  switch (state) {
    case 'GRANTED':
      return { text: 'Allowed', className: 'text-[#34D399]' };
    case 'DENIED':
      return { text: 'Denied', className: 'text-[#F87171]' };
    case 'ANDROID_NATIVE_ONLY':
      return { text: 'Android App', className: 'text-[#C084FC]' };
    case 'UNAVAILABLE':
      return { text: 'Browser N/A', className: 'text-[#94A3B8]' };
    default:
      return { text: 'Tap to Allow', className: 'text-[#22D3EE]' };
  }
}

export const StudioPermissionsPanel: React.FC<StudioPermissionsPanelProps> = ({
  permissionStates,
  onRequestPermission,
  onRefreshPermissions,
  busyPermissionId = null,
  permissionNotice = null,
  defaultExpanded = false,
}) => {
  const [expanded, setExpanded] = useState<boolean>(defaultExpanded);
  const summary = evaluateStudioPermissionReadiness(permissionStates);

  return (
    <section
      data-testid="studio-permissions-panel"
      className="rounded-2xl border border-[#23263A] bg-[#11131E] overflow-hidden"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 sm:px-5">
        <div className="flex items-center gap-3 min-w-0">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-[#7C3AED]/45 bg-[#1B1433] text-[#C084FC]">
            <ShieldCheck className="h-5 w-5" />
          </div>
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-sm font-bold text-white">TGK Live Permissions</h2>
              <span className="font-mono text-[11px] text-[#22D3EE] tabular-nums">
                {summary.grantedCount}/{summary.webActionableTotal} Web · {summary.androidNativeCount}{' '}
                Android
              </span>
            </div>
            <p className="mt-0.5 text-xs text-[#94A3B8]">
              Camera, Mic, Screen Cast, Floating Overlay, Media &amp; Background Broadcast Access.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            data-testid="refresh-studio-permissions-btn"
            onClick={onRefreshPermissions}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-[#2A2E45] bg-[#171A29] px-3 py-1.5 text-xs font-semibold text-[#CBD5E1] hover:border-[#7C3AED]/60 hover:text-white cursor-pointer"
          >
            <RefreshCw className="h-3.5 w-3.5 text-[#22D3EE]" />
            <span>Check</span>
          </button>
          <button
            type="button"
            data-testid="toggle-studio-permissions-btn"
            aria-expanded={expanded}
            onClick={() => setExpanded((prev) => !prev)}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-[#7C3AED]/55 bg-[#191430] px-3.5 py-1.5 text-xs font-semibold text-[#E9D5FF] hover:bg-[#231B45] cursor-pointer"
          >
            <span>{expanded ? 'Hide' : 'Manage'}</span>
            {expanded ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
          </button>
        </div>
      </div>

      {permissionNotice && (
        <div
          data-testid="studio-permission-notice"
          className="mx-4 mb-3 rounded-xl border border-[#7C3AED]/40 bg-[#1B1433] px-3.5 py-2 text-xs text-[#E9D5FF] sm:mx-5"
        >
          {permissionNotice}
        </div>
      )}

      {expanded && (
        <div
          data-testid="studio-permissions-list"
          className="border-t border-[#1F2337] p-4 sm:p-5 space-y-3"
        >
          <div className="grid grid-cols-1 gap-2.5 md:grid-cols-2">
            {STUDIO_PERMISSION_SPECS.map((spec) => {
              const Icon = ICON_BY_ID[spec.id];
              const state = permissionStates[spec.id];
              const meta = stateLabel(state);
              const isBusy = busyPermissionId === spec.id;

              return (
                <div
                  key={spec.id}
                  data-testid={`studio-perm-row-${spec.id}`}
                  className="flex items-start justify-between gap-3 rounded-xl border border-[#21253A] bg-[#0B0D16] p-3.5"
                >
                  <div className="flex items-start gap-3 min-w-0">
                    <div className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-[#282D45] bg-[#141726] text-[#C084FC]">
                      <Icon className="h-4 w-4" />
                    </div>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-xs font-bold text-white">{spec.title}</span>
                        <span className={`font-mono text-[10px] font-semibold ${meta.className}`}>
                          {meta.text}
                        </span>
                      </div>
                      <p className="mt-1 text-[11px] leading-relaxed text-[#94A3B8]">
                        {spec.purpose}
                      </p>
                      <div className="mt-1.5 font-mono text-[10px] text-[#64748B] truncate">
                        {spec.androidPermissions.map((p) => p.replace('android.permission.', '')).join(' · ')}
                      </div>
                    </div>
                  </div>

                  {spec.webSupported ? (
                    <button
                      type="button"
                      data-testid={`request-perm-${spec.id}`}
                      disabled={isBusy || state === 'GRANTED'}
                      onClick={() => onRequestPermission(spec.id)}
                      className={`shrink-0 min-h-[34px] rounded-xl px-3 py-1.5 text-[11px] font-bold transition-colors cursor-pointer ${
                        state === 'GRANTED'
                          ? 'border border-[#10B981]/35 bg-[#10B981]/10 text-[#34D399] cursor-default'
                          : 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white hover:opacity-90 disabled:opacity-50'
                      }`}
                    >
                      {state === 'GRANTED' ? (
                        <span className="inline-flex items-center gap-1">
                          <CheckCircle2 className="h-3.5 w-3.5" />
                          Ready
                        </span>
                      ) : isBusy ? (
                        'Checking...'
                      ) : (
                        'Allow'
                      )}
                    </button>
                  ) : (
                    <span className="inline-flex shrink-0 items-center gap-1 rounded-xl border border-[#2B2645] bg-[#151226] px-2.5 py-1.5 text-[10px] font-semibold text-[#C084FC]">
                      <Smartphone className="h-3 w-3" />
                      APK
                    </span>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}
    </section>
  );
};
