import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  FolderPlus,
  Headphones,
  Mic,
  MicOff,
  Radio,
  RefreshCw,
  Save,
  ShieldAlert,
  Sliders,
  Sparkles,
  Volume2,
  XCircle,
} from 'lucide-react';
import {
  AudioBusConfig,
  AudioInputDevice,
  AudioRoutingMode,
  FiveBandEq,
  evaluateMonitoringSafety,
} from '../../studio/studioEngine';
import {
  AudioClippingAlert,
  AudioConsolePreset,
  AudioConsoleProfile,
  BUILT_IN_AUDIO_PRESETS,
  BuiltInAudioPresetId,
  ConsoleChannelConfig,
  ConsoleChannelId,
  applyBuiltInAudioPreset,
  autoTrimVolume,
  computeSoloMuteMask,
  createInitialAudioProfiles,
  createInitialConsoleChannels,
  mixFourChannels,
  resolveMicrophoneFailover,
} from '../../studio/audioConsole';

interface AudioStudioViewProps {
  audioInputs: AudioInputDevice[];
  selectedMicId: string;
  onSelectMic: (id: string) => void;
  onRefreshDevices: () => void;
  routingMode: AudioRoutingMode;
  onRoutingModeChange: (mode: AudioRoutingMode) => void;
  headphonesConnected: boolean;
  onToggleHeadphonesSimulated: (connected: boolean) => void;
  monitoringEnabled: boolean;
  onToggleMonitoring: (enabled: boolean) => void;
  masterVolume: number;
  onMasterVolumeChange: (val: number) => void;
  limiterCeilingDb: number;
  onLimiterCeilingChange: (val: number) => void;
  avSyncOffsetMs: number;
  onAvSyncOffsetChange: (val: number) => void;
  micBus: AudioBusConfig;
  gameBus: AudioBusConfig;
  micLevelDb: number;
  micPermissionStatus: 'UNKNOWN' | 'GRANTED' | 'DENIED';
  onRequestMicPermission: () => void;
  onUpdateBus: (busId: 'mic' | 'game', patch: Partial<AudioBusConfig>) => void;
}

const PREFS_STORAGE_KEY = 'tgk_audio_console_prefs_v1';

const EQ_BANDS: ReadonlyArray<{ key: keyof FiveBandEq; label: string }> = [
  { key: 'low80HzDb', label: '80 Hz' },
  { key: 'lowMid250HzDb', label: '250 Hz' },
  { key: 'mid1kHzDb', label: '1 kHz' },
  { key: 'highMid4kHzDb', label: '4 kHz' },
  { key: 'high12kHzDb', label: '12 kHz' },
];

const CHANNEL_ORDER: ReadonlyArray<ConsoleChannelId> = ['mic', 'game', 'external', 'media'];

function meterWidthClass(percent: number): string {
  if (percent >= 92) return 'w-full';
  if (percent >= 80) return 'w-11/12';
  if (percent >= 70) return 'w-5/6';
  if (percent >= 60) return 'w-2/3';
  if (percent >= 50) return 'w-1/2';
  if (percent >= 40) return 'w-2/5';
  if (percent >= 30) return 'w-1/3';
  if (percent >= 20) return 'w-1/5';
  if (percent >= 10) return 'w-1/12';
  return 'w-0';
}

function loadSavedConsolePresets(): AudioConsolePreset[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(PREFS_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as { savedPresets?: AudioConsolePreset[] };
    return Array.isArray(parsed.savedPresets) ? parsed.savedPresets : [];
  } catch {
    return [];
  }
}

export const AudioStudioView: React.FC<AudioStudioViewProps> = ({
  audioInputs,
  selectedMicId,
  onSelectMic,
  onRefreshDevices,
  routingMode,
  onRoutingModeChange,
  headphonesConnected,
  onToggleHeadphonesSimulated,
  monitoringEnabled,
  onToggleMonitoring,
  masterVolume,
  onMasterVolumeChange,
  limiterCeilingDb,
  onLimiterCeilingChange,
  avSyncOffsetMs,
  onAvSyncOffsetChange,
  micBus,
  gameBus,
  micLevelDb,
  micPermissionStatus,
  onRequestMicPermission,
  onUpdateBus,
}) => {
  const [subTab, setSubTab] = useState<'console' | 'compatibility'>('console');
  const [activeDspChannel, setActiveDspChannel] = useState<ConsoleChannelId>('mic');

  // 4-Channel Professional Console State (synced with parent micBus / gameBus)
  const [channels, setChannels] = useState<Record<ConsoleChannelId, ConsoleChannelConfig>>(() =>
    createInitialConsoleChannels(micBus, gameBus),
  );
  const [profiles, setProfiles] = useState<AudioConsoleProfile[]>(createInitialAudioProfiles);
  const [activeProfileId, setActiveProfileId] = useState<string>('prof-streaming');
  const [activeBuiltInPreset, setActiveBuiltInPreset] = useState<BuiltInAudioPresetId | null>(
    'VOICE_CLARITY',
  );
  const [savedPresets, setSavedPresets] = useState<AudioConsolePreset[]>(loadSavedConsolePresets);
  const [newPresetName, setNewPresetName] = useState('');
  const [newProfileName, setNewProfileName] = useState('');

  // Device Preference Preservation & Disconnect Failover State
  const [preferredMicId, setPreferredMicId] = useState<string | null>(() => {
    if (typeof window === 'undefined') return selectedMicId;
    try {
      const raw = window.localStorage.getItem(PREFS_STORAGE_KEY);
      if (!raw) return selectedMicId;
      const parsed = JSON.parse(raw) as { preferredMicId?: string };
      return parsed.preferredMicId ?? selectedMicId;
    } catch {
      return selectedMicId;
    }
  });
  const [systemNotice, setSystemNotice] = useState<string | null>(null);

  // Real DSP Metering & Automatic Clipping Alert State
  const [dspMeters, setDspMeters] = useState<Record<ConsoleChannelId | 'master', number>>({
    mic: -60,
    game: -96,
    external: -96,
    media: -96,
    master: -60,
  });
  const [clippingAlert, setClippingAlert] = useState<AudioClippingAlert | null>(null);

  // Persist user audio preferences to localStorage
  useEffect(() => {
    if (typeof window === 'undefined') return;
    try {
      window.localStorage.setItem(
        PREFS_STORAGE_KEY,
        JSON.stringify({
          preferredMicId,
          activeProfileId,
          routingMode,
          savedPresets,
        }),
      );
    } catch {
      /* ignore storage quota errors */
    }
  }, [preferredMicId, activeProfileId, routingMode, savedPresets]);

  // Sync external USB interface availability & handle microphone disconnect failover automatically
  useEffect(() => {
    const hasExternalUsb = audioInputs.some(
      (d) => d.available && d.category === 'USB_AUDIO_INTERFACE',
    );
    setChannels((prev) => ({
      ...prev,
      external: {
        ...prev.external,
        available: hasExternalUsb,
        unavailableReason: hasExternalUsb
          ? null
          : 'Connect an external USB audio interface or line-in adapter to activate.',
      },
    }));

    const failover = resolveMicrophoneFailover(audioInputs, selectedMicId, preferredMicId);
    if (failover.activeDeviceId && failover.activeDeviceId !== selectedMicId) {
      onSelectMic(failover.activeDeviceId);
    }
    if (failover.notice) {
      setSystemNotice(failover.notice);
    }
  }, [audioInputs, selectedMicId, preferredMicId, onSelectMic]);

  // Keep mic/game fader changes synced from parent if modified in Live Studio
  useEffect(() => {
    setChannels((prev) => ({
      ...prev,
      mic: { ...prev.mic, volume: micBus.volume, muted: micBus.muted },
      game: { ...prev.game, volume: gameBus.volume, muted: gameBus.muted },
    }));
  }, [micBus.volume, micBus.muted, gameBus.volume, gameBus.muted]);

  const selectedDevice =
    audioInputs.find((d) => d.id === selectedMicId) ?? audioInputs[0];

  const monitoringSafety = evaluateMonitoringSafety({
    wiredOrUsbHeadphonesConnected: headphonesConnected,
    routingMode,
    activeInputCategory: selectedDevice?.category ?? 'INTERNAL_MIC',
  });

  // Automatically kill per-channel monitoring if headphones disconnect
  useEffect(() => {
    if (!monitoringSafety.allowed) {
      setChannels((prev) => ({
        mic: { ...prev.mic, monitoring: false },
        game: { ...prev.game, monitoring: false },
        external: { ...prev.external, monitoring: false },
        media: { ...prev.media, monitoring: false },
      }));
    }
  }, [monitoringSafety.allowed]);

  // Live clipping check when browser mic peaks near 0 dBFS
  useEffect(() => {
    const effectiveMicDb = channels.mic.muted
      ? -96
      : micLevelDb + 20 * Math.log10(Math.max(0.01, channels.mic.volume));
    if (effectiveMicDb >= -0.5) {
      setClippingAlert({
        channelId: 'mic',
        channelLabel: channels.mic.label,
        peakDbfs: effectiveMicDb,
        message: `Microphone input clipping (${effectiveMicDb.toFixed(1)} dBFS). Lower fader or tap Auto-Trim.`,
      });
    }
  }, [micLevelDb, channels.mic.volume, channels.mic.muted, channels.mic.label]);

  const soloMask = useMemo(() => computeSoloMuteMask(channels), [channels]);
  const activeChannel = channels[activeDspChannel];

  const updateChannel = (id: ConsoleChannelId, patch: Partial<ConsoleChannelConfig>) => {
    setChannels((prev) => {
      const next = { ...prev, [id]: { ...prev[id], ...patch } };
      return next;
    });
    if (id === 'mic' || id === 'game') {
      onUpdateBus(id, patch);
    }
  };

  const handleManualSelectMic = (deviceId: string) => {
    setPreferredMicId(deviceId);
    onSelectMic(deviceId);
    const chosen = audioInputs.find((d) => d.id === deviceId);
    if (chosen) {
      setSystemNotice(`Saved preferred microphone: ${chosen.label}`);
    }
  };

  const handleApplyBuiltInPreset = (presetId: BuiltInAudioPresetId) => {
    const result = applyBuiltInAudioPreset(presetId, channels);
    setChannels(result.channels);
    setActiveBuiltInPreset(presetId);
    onLimiterCeilingChange(result.masterLimiterCeilingDb);
    onUpdateBus('mic', result.channels.mic);
    onUpdateBus('game', result.channels.game);
    const label = BUILT_IN_AUDIO_PRESETS.find((p) => p.id === presetId)?.label ?? presetId;
    setSystemNotice(`Applied ${label} DSP preset across console channels.`);
  };

  const handleSaveCustomPreset = (e: React.FormEvent) => {
    e.preventDefault();
    const name = newPresetName.trim() || `Custom Preset ${savedPresets.length + 1}`;
    const preset: AudioConsolePreset = {
      id: `ap-${Date.now()}`,
      name,
      builtInOrigin: activeBuiltInPreset,
      channels: {
        mic: { ...channels.mic, eq: { ...channels.mic.eq } },
        game: { ...channels.game, eq: { ...channels.game.eq } },
        external: { ...channels.external, eq: { ...channels.external.eq } },
        media: { ...channels.media, eq: { ...channels.media.eq } },
      },
      masterVolume,
      limiterCeilingDb,
      avSyncOffsetMs,
    };
    setSavedPresets((prev) => [preset, ...prev]);
    setNewPresetName('');
    setSystemNotice(`Saved custom audio preset "${name}" to device preferences.`);
  };

  const handleLoadSavedPreset = (preset: AudioConsolePreset) => {
    setChannels(preset.channels);
    onMasterVolumeChange(preset.masterVolume);
    onLimiterCeilingChange(preset.limiterCeilingDb);
    onAvSyncOffsetChange(preset.avSyncOffsetMs);
    onUpdateBus('mic', preset.channels.mic);
    onUpdateBus('game', preset.channels.game);
    setActiveBuiltInPreset(preset.builtInOrigin);
    setSystemNotice(`Loaded saved preset "${preset.name}".`);
  };

  const handleSwitchProfile = (profile: AudioConsoleProfile) => {
    setActiveProfileId(profile.id);
    setChannels(profile.channels);
    onRoutingModeChange(profile.routingMode);
    onMasterVolumeChange(profile.masterVolume);
    onLimiterCeilingChange(profile.limiterCeilingDb);
    onAvSyncOffsetChange(profile.avSyncOffsetMs);
    onUpdateBus('mic', profile.channels.mic);
    onUpdateBus('game', profile.channels.game);
    setSystemNotice(`Switched to "${profile.name}" audio profile.`);
  };

  const handleCreateProfile = (e: React.FormEvent) => {
    e.preventDefault();
    const name = newProfileName.trim() || `Studio Profile ${profiles.length + 1}`;
    const created: AudioConsoleProfile = {
      id: `prof-${Date.now()}`,
      name,
      routingMode,
      activePresetLabel: activeBuiltInPreset ?? 'Custom',
      channels: {
        mic: { ...channels.mic, eq: { ...channels.mic.eq } },
        game: { ...channels.game, eq: { ...channels.game.eq } },
        external: { ...channels.external, eq: { ...channels.external.eq } },
        media: { ...channels.media, eq: { ...channels.media.eq } },
      },
      masterVolume,
      limiterCeilingDb,
      avSyncOffsetMs,
    };
    setProfiles((prev) => [...prev, created]);
    setActiveProfileId(created.id);
    setNewProfileName('');
    setSystemNotice(`Created separate audio profile "${name}".`);
  };

  /**
   * Runs a real 48 kHz Float32 PCM diagnostic sweep through mixFourChannels() to verify
   * live DSP metering, solo-in-place, brickwall limiter, and automatic clipping detection.
   */
  const handleRunRealDspSignalCheck = () => {
    const N = 1024;
    const makeSine = (freq: number, amp: number) => {
      const arr = new Float32Array(N);
      for (let i = 0; i < N; i++) {
        arr[i] = Math.sin((2 * Math.PI * freq * i) / 48_000) * amp;
      }
      return arr;
    };
    const res = mixFourChannels(
      {
        mic: makeSine(440, 0.85),
        game: channels.game.available ? makeSine(220, 0.45) : undefined,
        external: channels.external.available ? makeSine(330, 0.4) : undefined,
        media: makeSine(660, 0.35),
      },
      channels,
      masterVolume,
      limiterCeilingDb,
    );
    setDspMeters({
      mic: res.channelBlocks.mic.peakDbfs,
      game: res.channelBlocks.game.peakDbfs,
      external: res.channelBlocks.external.peakDbfs,
      media: res.channelBlocks.media.peakDbfs,
      master: res.masterBlock.peakDbfs,
    });
    setClippingAlert(res.clippingAlert);
    setSystemNotice(
      res.clippingAlert
        ? res.clippingAlert.message
        : `4-Channel PCM DSP verified: Master peak ${res.masterBlock.peakDbfs.toFixed(1)} dBFS (limiter safe).`,
    );
  };

  const handleAutoTrimClipping = () => {
    if (!clippingAlert) return;
    if (clippingAlert.channelId === 'master') {
      const nextVol = autoTrimVolume(masterVolume);
      onMasterVolumeChange(nextVol);
      setSystemNotice(`Auto-trimmed Master Output to ${Math.round(nextVol * 100)}% to eliminate clipping.`);
    } else {
      const id = clippingAlert.channelId;
      const nextVol = autoTrimVolume(channels[id].volume);
      updateChannel(id, { volume: nextVol });
      setSystemNotice(
        `Auto-trimmed ${channels[id].label} to ${Math.round(nextVol * 100)}% to eliminate clipping.`,
      );
    }
    setClippingAlert(null);
  };

  const supportsMediaDevices =
    typeof navigator !== 'undefined' && Boolean(navigator.mediaDevices?.enumerateDevices);
  const supportsAudioContext =
    typeof window !== 'undefined' &&
    Boolean(window.AudioContext || (window as unknown as { webkitAudioContext?: unknown }).webkitAudioContext);

  const compatibilityRows = [
    {
      feature: 'Internal Microphone, Wired Headset, USB-C Mic & USB Audio Interface',
      supported: supportsMediaDevices,
      detail: supportsMediaDevices
        ? 'Detected live via MediaDevices API; native Android monitors hot-plug via AudioDeviceCallback and restores preferred mic preferences on reconnect.'
        : 'Audio device enumeration unavailable in this browser runtime.',
    },
    {
      feature: 'Internal Gameplay / Device Audio Capture',
      supported: false,
      detail:
        'Requires Android 10+ (API 29) AudioPlaybackCapture with active MediaProjection consent. Apps opting out with allowAudioPlaybackCapture=false are respected and blocked by Android OS.',
    },
    {
      feature: 'Bluetooth Audio Input (SCO / LE Audio)',
      supported: true,
      detail:
        'Supported within Android OS routing policies: Bluetooth SCO runs 8–16 kHz mono and disables direct headphone monitoring to eliminate duplex echo.',
    },
    {
      feature: 'External USB Audio Interface & 4-Channel Real PCM DSP',
      supported: supportsAudioContext,
      detail:
        'Independent 4-channel PCM DSP (Microphone, Internal Gameplay, External Audio, Media Playback) with Noise Suppression, Gate, Compressor, 5-Band Biquad EQ, Delay, Limiter, and Automatic Clipping Warning.',
    },
    {
      feature: 'Acoustic Feedback Loop Prevention',
      supported: true,
      detail:
        'AudioFeedbackLoopGuard requires wired or USB headphones for input monitoring and automatically disables monitoring when headphones disconnect.',
    },
  ];

  return (
    <div className="space-y-5">
      {/* Header + Mode Switcher */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-lg font-semibold text-white">Professional Audio Console</h1>
          <p className="mt-0.5 text-xs text-[#94A3B8]">
            4-channel independent mixer (Mic, Gameplay, External, Media), Mute/Solo/Monitor,
            studio DSP presets, audio profiles, and automatic clipping protection.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleRunRealDspSignalCheck}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#00E5FF]/45 bg-[#00E5FF]/10 px-3 py-1.5 text-xs font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
          >
            <Activity className="h-3.5 w-3.5" />
            <span>Run DSP Signal Check</span>
          </button>
          <div className="inline-flex rounded-lg border border-[#262F42] bg-[#141925] p-1">
            <button
              type="button"
              onClick={() => setSubTab('console')}
              className={`rounded-md px-3 py-1 text-xs font-semibold transition-colors cursor-pointer ${
                subTab === 'console'
                  ? 'bg-[#287BFF] text-white'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              Audio Console
            </button>
            <button
              type="button"
              onClick={() => setSubTab('compatibility')}
              className={`rounded-md px-3 py-1 text-xs font-semibold transition-colors cursor-pointer ${
                subTab === 'compatibility'
                  ? 'bg-[#287BFF] text-white'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              Device Compatibility
            </button>
          </div>
        </div>
      </div>

      {/* Automatic Clipping Warning Banner */}
      {clippingAlert && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#EF4444]/60 bg-[#EF4444]/15 px-4 py-3 text-xs">
          <div className="flex items-start gap-2.5">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#FDA4AF]" />
            <div>
              <div className="font-mono font-bold uppercase tracking-wider text-[#FDA4AF]">
                Automatic Clipping Warning · {clippingAlert.channelLabel}
              </div>
              <p className="mt-0.5 text-[#FECDD3]">{clippingAlert.message}</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={handleAutoTrimClipping}
              className="rounded-md bg-[#EF4444] px-3 py-1.5 font-semibold text-white hover:bg-[#DC2626] cursor-pointer"
            >
              Auto-Trim (-15%)
            </button>
            <button
              type="button"
              onClick={() => setClippingAlert(null)}
              className="rounded-md border border-[#FDA4AF]/40 px-2.5 py-1.5 text-[#FECDD3] hover:text-white cursor-pointer"
            >
              Dismiss
            </button>
          </div>
        </div>
      )}

      {systemNotice && !clippingAlert && (
        <div className="rounded-lg border border-[#00E5FF]/35 bg-[#00E5FF]/10 px-3.5 py-2 text-xs text-[#E2E8F0]">
          {systemNotice}
        </div>
      )}

      {subTab === 'compatibility' ? (
        <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#262F42] pb-4">
            <div>
              <h2 className="text-sm font-semibold text-white">
                Hardware &amp; Android Audio Policy Matrix
              </h2>
              <p className="mt-0.5 text-xs text-[#94A3B8]">
                Honest runtime compatibility — unsupported capture paths are never faked as active.
              </p>
            </div>
            <div className="flex items-center gap-2 text-xs">
              <span className="font-mono text-[#94A3B8]">
                Mic Permission: <strong className="text-white">{micPermissionStatus}</strong>
              </span>
              <button
                type="button"
                onClick={onRequestMicPermission}
                className="rounded-md border border-[#00E5FF]/40 bg-[#00E5FF]/10 px-3 py-1.5 font-medium text-[#00E5FF] cursor-pointer"
              >
                Verify Mic Access
              </button>
            </div>
          </div>

          <div className="space-y-2.5">
            {compatibilityRows.map((row) => (
              <div
                key={row.feature}
                className="flex items-start gap-3 rounded-lg border border-[#232B3D] bg-[#11151E] p-3.5"
              >
                {row.supported ? (
                  <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-[#00E5FF]" />
                ) : (
                  <XCircle className="mt-0.5 h-4 w-4 shrink-0 text-[#F59E0B]" />
                )}
                <div className="space-y-1">
                  <div className="text-xs font-semibold text-white">{row.feature}</div>
                  <p className="text-xs leading-relaxed text-[#94A3B8]">{row.detail}</p>
                </div>
              </div>
            ))}
          </div>
        </section>
      ) : (
        <div className="space-y-5">
          {/* Audio Profiles & Built-in / Saved Presets Strip */}
          <section className="grid grid-cols-1 gap-4 rounded-xl border border-[#262F42] bg-[#141925] p-4 lg:grid-cols-12 text-xs">
            {/* Separate Audio Profiles */}
            <div className="lg:col-span-6 space-y-2.5">
              <div className="flex items-center gap-2 font-semibold text-white">
                <Radio className="h-4 w-4 text-[#00E5FF]" />
                <span>Separate Audio Profiles</span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {profiles.map((prof) => (
                  <button
                    key={prof.id}
                    type="button"
                    onClick={() => handleSwitchProfile(prof)}
                    className={`rounded-md border px-2.5 py-1.5 font-medium cursor-pointer ${
                      prof.id === activeProfileId
                        ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                        : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1] hover:text-white'
                    }`}
                  >
                    {prof.name}
                  </button>
                ))}
              </div>
              <form onSubmit={handleCreateProfile} className="flex gap-2">
                <input
                  type="text"
                  value={newProfileName}
                  onChange={(e) => setNewProfileName(e.target.value)}
                  placeholder="New profile (e.g. Podcast Dual-Mic)"
                  className="flex-1 rounded-md border border-[#2B354B] bg-[#0F131C] px-2.5 py-1.5 text-white focus:border-[#00E5FF] focus:outline-none"
                />
                <button
                  type="submit"
                  className="inline-flex items-center gap-1 rounded-md border border-[#00E5FF]/45 bg-[#00E5FF]/10 px-2.5 py-1.5 font-semibold text-[#00E5FF] cursor-pointer"
                >
                  <FolderPlus className="h-3.5 w-3.5" />
                  <span>Add Profile</span>
                </button>
              </form>
            </div>

            {/* Built-in Presets (Voice Clarity, Gaming, Music) + Saved Custom Presets */}
            <div className="lg:col-span-6 space-y-2.5 border-t border-[#262F42] pt-3 lg:border-t-0 lg:border-l lg:pl-4 lg:pt-0">
              <div className="flex items-center gap-2 font-semibold text-white">
                <Sparkles className="h-4 w-4 text-[#8B5CF6]" />
                <span>Audio Presets (Voice Clarity · Gaming · Music)</span>
              </div>
              <div className="grid grid-cols-3 gap-1.5">
                {BUILT_IN_AUDIO_PRESETS.map((preset) => (
                  <button
                    key={preset.id}
                    type="button"
                    onClick={() => handleApplyBuiltInPreset(preset.id)}
                    className={`rounded-md border px-2 py-1.5 text-left cursor-pointer ${
                      activeBuiltInPreset === preset.id
                        ? 'border-[#8B5CF6] bg-[#8B5CF6]/20 text-white'
                        : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1] hover:text-white'
                    }`}
                  >
                    <div className="font-semibold truncate">{preset.label}</div>
                  </button>
                ))}
              </div>
              <form onSubmit={handleSaveCustomPreset} className="flex gap-2">
                <input
                  type="text"
                  value={newPresetName}
                  onChange={(e) => setNewPresetName(e.target.value)}
                  placeholder="Save current console as preset..."
                  className="flex-1 rounded-md border border-[#2B354B] bg-[#0F131C] px-2.5 py-1.5 text-white focus:border-[#8B5CF6] focus:outline-none"
                />
                <button
                  type="submit"
                  className="inline-flex items-center gap-1 rounded-md bg-[#287BFF] px-3 py-1.5 font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
                >
                  <Save className="h-3.5 w-3.5" />
                  <span>Save Preset</span>
                </button>
              </form>
              {savedPresets.length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {savedPresets.map((sp) => (
                    <button
                      key={sp.id}
                      type="button"
                      onClick={() => handleLoadSavedPreset(sp)}
                      className="rounded border border-[#8B5CF6]/40 bg-[#8B5CF6]/10 px-2 py-1 text-[11px] text-[#DDD6FE] hover:text-white cursor-pointer"
                    >
                      Recall: {sp.name}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </section>

          {/* 4-Channel Professional Mixer + Master Output */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] pb-3">
              <div className="flex items-center gap-2">
                <Sliders className="h-4 w-4 text-[#00E5FF]" />
                <h2 className="text-sm font-semibold text-white">
                  4-Channel Audio Mixer &amp; Master Output
                </h2>
              </div>
              <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                48 kHz PCM · Master Limiter {limiterCeilingDb.toFixed(1)} dBFS · A/V Sync {avSyncOffsetMs} ms
              </span>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-5 text-xs">
              {CHANNEL_ORDER.map((id) => {
                const ch = channels[id];
                const isAudible = soloMask[id];
                const liveDb =
                  id === 'mic'
                    ? Math.max(micLevelDb, dspMeters.mic)
                    : dspMeters[id];
                const meterPct = isAudible
                  ? Math.max(0, Math.min(100, ((liveDb + 60) / 60) * 100))
                  : 0;
                const isClipping = clippingAlert?.channelId === id;
                const isSelectedForDsp = activeDspChannel === id;

                return (
                  <div
                    key={id}
                    onClick={() => setActiveDspChannel(id)}
                    className={`rounded-lg border p-3.5 space-y-3 transition-colors cursor-pointer ${
                      isClipping
                        ? 'border-[#EF4444] bg-[#EF4444]/10'
                        : isSelectedForDsp
                          ? 'border-[#00E5FF] bg-[#11151E]'
                          : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660]'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-1.5">
                      <div className="min-w-0">
                        <div className="truncate font-semibold text-white">{ch.label}</div>
                        <div className="font-mono text-[10px] text-[#94A3B8]">
                          {ch.available ? 'READY' : 'OS/HW REQUIRED'}
                        </div>
                      </div>
                      {isClipping && (
                        <span className="rounded bg-[#EF4444] px-1.5 py-0.5 font-mono text-[9px] font-bold text-white">
                          CLIP
                        </span>
                      )}
                    </div>

                    {/* Level Meter */}
                    <div className="space-y-1">
                      <div className="h-2 w-full overflow-hidden rounded-full bg-[#090C12]">
                        <div
                          className={`h-full transition-all duration-75 ${meterWidthClass(meterPct)} ${
                            isClipping
                              ? 'bg-[#EF4444]'
                              : id === 'mic'
                                ? 'bg-[#00E5FF]'
                                : 'bg-[#8B5CF6]'
                          }`}
                        />
                      </div>
                      <div className="flex justify-between font-mono text-[10px] text-[#94A3B8] tabular-nums">
                        <span>{isAudible ? `${liveDb.toFixed(1)} dB` : 'SILENCED'}</span>
                        <span>{Math.round(ch.volume * 100)}%</span>
                      </div>
                    </div>

                    {/* Volume Fader */}
                    <input
                      type="range"
                      min={0}
                      max={150}
                      value={Math.round(ch.volume * 100)}
                      onClick={(e) => e.stopPropagation()}
                      onChange={(e) =>
                        updateChannel(id, { volume: Number(e.target.value) / 100 })
                      }
                      aria-label={`${ch.label} Volume`}
                      className="w-full accent-[#00E5FF]"
                    />

                    {/* Mute / Solo / Monitor Controls */}
                    <div
                      className="grid grid-cols-3 gap-1"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <button
                        type="button"
                        onClick={() => updateChannel(id, { muted: !ch.muted })}
                        className={`rounded border py-1 font-mono text-[10px] font-semibold cursor-pointer ${
                          ch.muted
                            ? 'border-[#EF4444]/60 bg-[#EF4444]/20 text-[#FDA4AF]'
                            : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1] hover:text-white'
                        }`}
                      >
                        {ch.muted ? 'MUTED' : 'MUTE'}
                      </button>
                      <button
                        type="button"
                        onClick={() => updateChannel(id, { solo: !ch.solo })}
                        className={`rounded border py-1 font-mono text-[10px] font-semibold cursor-pointer ${
                          ch.solo
                            ? 'border-[#8B5CF6] bg-[#8B5CF6]/25 text-white'
                            : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1] hover:text-white'
                        }`}
                      >
                        SOLO
                      </button>
                      <button
                        type="button"
                        disabled={!monitoringSafety.allowed}
                        onClick={() => updateChannel(id, { monitoring: !ch.monitoring })}
                        title={monitoringSafety.reason}
                        className={`rounded border py-1 font-mono text-[10px] font-semibold ${
                          !monitoringSafety.allowed
                            ? 'border-[#232B3D] bg-[#0F131C] text-[#64748B] cursor-not-allowed'
                            : ch.monitoring
                              ? 'border-[#00E5FF] bg-[#00E5FF]/20 text-[#00E5FF] cursor-pointer'
                              : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1] cursor-pointer'
                        }`}
                      >
                        MON
                      </button>
                    </div>
                  </div>
                );
              })}

              {/* Master Output Fader Card */}
              <div
                className={`rounded-lg border p-3.5 space-y-3 ${
                  clippingAlert?.channelId === 'master'
                    ? 'border-[#EF4444] bg-[#EF4444]/10'
                    : 'border-[#287BFF]/55 bg-[#11151E]'
                }`}
              >
                <div className="flex items-start justify-between gap-1.5">
                  <div>
                    <div className="font-semibold text-white">Master Output</div>
                    <div className="font-mono text-[10px] text-[#00E5FF]">BRICKWALL LIMITER</div>
                  </div>
                  <Volume2 className="h-4 w-4 text-[#287BFF]" />
                </div>

                <div className="space-y-1">
                  <div className="h-2 w-full overflow-hidden rounded-full bg-[#090C12]">
                    <div
                      className={`h-full transition-all duration-75 ${meterWidthClass(
                        Math.max(0, Math.min(100, ((dspMeters.master + 60) / 60) * 100)),
                      )} ${clippingAlert?.channelId === 'master' ? 'bg-[#EF4444]' : 'bg-[#287BFF]'}`}
                    />
                  </div>
                  <div className="flex justify-between font-mono text-[10px] text-[#94A3B8] tabular-nums">
                    <span>{dspMeters.master.toFixed(1)} dB</span>
                    <span>{Math.round(masterVolume * 100)}%</span>
                  </div>
                </div>

                <input
                  type="range"
                  min={0}
                  max={150}
                  value={Math.round(masterVolume * 100)}
                  onChange={(e) => onMasterVolumeChange(Number(e.target.value) / 100)}
                  aria-label="Master Output Volume"
                  className="w-full accent-[#287BFF]"
                />

                <div className="flex justify-between font-mono text-[10px] text-[#94A3B8]">
                  <span>Ceil {limiterCeilingDb.toFixed(1)} dB</span>
                  <span>Sync {avSyncOffsetMs} ms</span>
                </div>
              </div>
            </div>
          </section>

          <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
            {/* Left: Input Device Manager + Headphone Feedback Guard */}
            <div className="xl:col-span-5 space-y-5">
              <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3.5">
                <div className="flex items-center justify-between border-b border-[#262F42] pb-3">
                  <div>
                    <h2 className="text-sm font-semibold text-white">Input Device Manager</h2>
                    <p className="text-[11px] text-[#94A3B8]">
                      Auto-detection, hot-plug disconnect recovery &amp; saved mic preference.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={onRefreshDevices}
                    className="inline-flex items-center gap-1.5 text-xs text-[#00E5FF] hover:underline cursor-pointer"
                  >
                    <RefreshCw className="h-3.5 w-3.5" />
                    <span>Scan</span>
                  </button>
                </div>

                <div className="space-y-2">
                  {audioInputs.map((dev) => {
                    const selected = dev.id === selectedMicId;
                    const isPreferred = dev.id === preferredMicId;
                    return (
                      <button
                        key={dev.id}
                        type="button"
                        disabled={!dev.available}
                        onClick={() => handleManualSelectMic(dev.id)}
                        className={`w-full rounded-lg border p-3 text-left transition-colors ${
                          !dev.available
                            ? 'border-[#232B3D] bg-[#0F131C] opacity-65 cursor-not-allowed'
                            : selected
                              ? 'border-[#00E5FF] bg-[#00E5FF]/10 cursor-pointer'
                              : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660] cursor-pointer'
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="truncate text-xs font-semibold text-white">
                            {dev.label}
                          </span>
                          <span className="font-mono text-[10px] text-[#00E5FF]">
                            {dev.available ? 'CONNECTED' : 'UNAVAILABLE'}
                          </span>
                        </div>
                        <div className="mt-1 flex items-center justify-between text-[11px] text-[#94A3B8]">
                          <span>{dev.category.replace(/_/g, ' ')}</span>
                          <span>
                            {dev.sampleRateHz / 1000} kHz · {dev.channels === 2 ? 'Stereo' : 'Mono'}
                            {isPreferred ? ' · Saved Pref' : ''}
                          </span>
                        </div>
                        {dev.limitationNote && (
                          <div className="mt-1.5 text-[11px] text-[#F59E0B]">
                            {dev.limitationNote}
                          </div>
                        )}
                      </button>
                    );
                  })}
                </div>

                <div className="pt-1 text-xs">
                  <label className="mb-1.5 block text-[#94A3B8]">Android Audio Routing Mode</label>
                  <select
                    value={routingMode}
                    onChange={(e) => onRoutingModeChange(e.target.value as AudioRoutingMode)}
                    className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-xs text-white"
                  >
                    <option value="AUTOMATIC">Automatic (Prefer USB / Wired)</option>
                    <option value="BUILT_IN_MIC">Internal Microphone</option>
                    <option value="USB_AUDIO">USB-C Mic / External USB Interface</option>
                    <option value="WIRED_HEADSET">Wired Headset Microphone</option>
                    <option value="BLUETOOTH_SCO_VOICE">Bluetooth Audio Input (SCO 16kHz Mono)</option>
                  </select>
                </div>
              </section>

              {/* Headphone Monitoring & Feedback Guard */}
              <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3 text-xs">
                <div className="flex items-center gap-2">
                  <Headphones className="h-4 w-4 text-[#8B5CF6]" />
                  <h2 className="text-sm font-semibold text-white">
                    Input Monitoring &amp; Feedback Guard
                  </h2>
                </div>

                <div className="flex items-center justify-between rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2.5">
                  <span className="text-[#CBD5E1]">Wired / USB Headphones Connected</span>
                  <button
                    type="button"
                    onClick={() => onToggleHeadphonesSimulated(!headphonesConnected)}
                    className={`rounded px-2.5 py-1 font-mono text-[11px] font-semibold cursor-pointer ${
                      headphonesConnected
                        ? 'bg-[#00E5FF]/15 text-[#00E5FF]'
                        : 'bg-[#181D28] text-[#94A3B8]'
                    }`}
                  >
                    {headphonesConnected ? 'CONNECTED' : 'NOT DETECTED'}
                  </button>
                </div>

                <div className="flex items-center justify-between rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2.5">
                  <span className="text-[#CBD5E1]">Master Direct Monitoring</span>
                  <button
                    type="button"
                    disabled={!monitoringSafety.allowed}
                    onClick={() => onToggleMonitoring(!monitoringEnabled)}
                    className={`rounded px-2.5 py-1 font-mono text-[11px] font-semibold ${
                      !monitoringSafety.allowed
                        ? 'bg-[#F43F5E]/10 text-[#FDA4AF] cursor-not-allowed'
                        : monitoringEnabled
                          ? 'bg-[#287BFF] text-white cursor-pointer'
                          : 'bg-[#181D28] text-[#CBD5E1] cursor-pointer'
                    }`}
                  >
                    {!monitoringSafety.allowed
                      ? 'LOCKED'
                      : monitoringEnabled
                        ? 'ACTIVE'
                        : 'ENABLE'}
                  </button>
                </div>

                <div
                  className={`flex items-start gap-2 rounded-lg border p-2.5 ${
                    monitoringSafety.allowed
                      ? 'border-[#00E5FF]/30 bg-[#00E5FF]/5 text-[#BAE6FD]'
                      : 'border-[#F59E0B]/40 bg-[#F59E0B]/10 text-[#FDE68A]'
                  }`}
                >
                  {monitoringSafety.allowed ? (
                    <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#00E5FF]" />
                  ) : (
                    <ShieldAlert className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#F59E0B]" />
                  )}
                  <span>{monitoringSafety.reason}</span>
                </div>
              </section>
            </div>

            {/* Right: Per-Channel DSP Rack (Noise Suppression, Gate, Compressor, 5-Band EQ, Limiter, Delay) */}
            <div className="xl:col-span-7">
              <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] pb-3">
                  <div className="flex items-center gap-2">
                    {activeChannel.muted ? (
                      <MicOff className="h-4 w-4 text-[#FDA4AF]" />
                    ) : (
                      <Mic className="h-4 w-4 text-[#00E5FF]" />
                    )}
                    <h2 className="text-sm font-semibold text-white">
                      DSP Rack: {activeChannel.label}
                    </h2>
                  </div>
                  <div className="inline-flex flex-wrap rounded-md border border-[#2B354B] bg-[#11151E] p-0.5 text-xs">
                    {CHANNEL_ORDER.map((id) => (
                      <button
                        key={id}
                        type="button"
                        onClick={() => setActiveDspChannel(id)}
                        className={`rounded px-2.5 py-1 font-medium cursor-pointer ${
                          activeDspChannel === id
                            ? 'bg-[#287BFF] text-white'
                            : 'text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {id === 'mic'
                          ? 'Mic'
                          : id === 'game'
                            ? 'Gameplay'
                            : id === 'external'
                              ? 'External'
                              : 'Media'}
                      </button>
                    ))}
                  </div>
                </div>

                {/* DSP Toggles */}
                <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-5 text-xs">
                  <DspToggle
                    label="Noise Suppress"
                    active={activeChannel.noiseSuppression}
                    onClick={() =>
                      updateChannel(activeDspChannel, {
                        noiseSuppression: !activeChannel.noiseSuppression,
                      })
                    }
                  />
                  <DspToggle
                    label="Noise Gate"
                    active={activeChannel.noiseGateEnabled}
                    onClick={() =>
                      updateChannel(activeDspChannel, {
                        noiseGateEnabled: !activeChannel.noiseGateEnabled,
                      })
                    }
                  />
                  <DspToggle
                    label="Compressor"
                    active={activeChannel.compressorEnabled}
                    onClick={() =>
                      updateChannel(activeDspChannel, {
                        compressorEnabled: !activeChannel.compressorEnabled,
                      })
                    }
                  />
                  <DspToggle
                    label="5-Band EQ"
                    active={activeChannel.eqEnabled}
                    onClick={() =>
                      updateChannel(activeDspChannel, { eqEnabled: !activeChannel.eqEnabled })
                    }
                  />
                  <DspToggle
                    label="Limiter"
                    active={activeChannel.limiterEnabled}
                    onClick={() =>
                      updateChannel(activeDspChannel, {
                        limiterEnabled: !activeChannel.limiterEnabled,
                      })
                    }
                  />
                </div>

                {/* Dynamics & Delay Sliders */}
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 text-xs">
                  <div>
                    <div className="mb-1 flex justify-between text-[#94A3B8]">
                      <span>Noise Gate Threshold</span>
                      <span className="font-mono text-white tabular-nums">
                        {activeChannel.noiseGateThresholdDb} dBFS
                      </span>
                    </div>
                    <input
                      type="range"
                      min={-60}
                      max={-10}
                      value={activeChannel.noiseGateThresholdDb}
                      onChange={(e) =>
                        updateChannel(activeDspChannel, {
                          noiseGateThresholdDb: Number(e.target.value),
                        })
                      }
                      className="w-full accent-[#00E5FF]"
                    />
                  </div>

                  <div>
                    <div className="mb-1 flex justify-between text-[#94A3B8]">
                      <span>Compressor Ratio</span>
                      <span className="font-mono text-white tabular-nums">
                        {activeChannel.compressorRatio.toFixed(1)} : 1
                      </span>
                    </div>
                    <input
                      type="range"
                      min={15}
                      max={80}
                      value={Math.round(activeChannel.compressorRatio * 10)}
                      onChange={(e) =>
                        updateChannel(activeDspChannel, {
                          compressorRatio: Number(e.target.value) / 10,
                        })
                      }
                      className="w-full accent-[#287BFF]"
                    />
                  </div>

                  <div>
                    <div className="mb-1 flex justify-between text-[#94A3B8]">
                      <span>Channel Audio Delay</span>
                      <span className="font-mono text-white tabular-nums">
                        {activeChannel.delayMs} ms
                      </span>
                    </div>
                    <input
                      type="range"
                      min={0}
                      max={500}
                      step={5}
                      value={activeChannel.delayMs}
                      onChange={(e) =>
                        updateChannel(activeDspChannel, { delayMs: Number(e.target.value) })
                      }
                      className="w-full accent-[#8B5CF6]"
                    />
                  </div>

                  <div>
                    <div className="mb-1 flex justify-between text-[#94A3B8]">
                      <span>Master A/V Sync Offset</span>
                      <span className="font-mono text-white tabular-nums">
                        {avSyncOffsetMs} ms
                      </span>
                    </div>
                    <input
                      type="range"
                      min={-200}
                      max={500}
                      step={5}
                      value={avSyncOffsetMs}
                      onChange={(e) => onAvSyncOffsetChange(Number(e.target.value))}
                      className="w-full accent-[#00E5FF]"
                    />
                  </div>
                </div>

                {/* 5-Band Parametric EQ */}
                <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3.5">
                  <div className="mb-3 flex items-center justify-between text-xs">
                    <span className="font-semibold text-white">5-Band Biquad Equalizer</span>
                    <span className="font-mono text-[11px] text-[#94A3B8]">-12 dB to +12 dB</span>
                  </div>
                  <div className="grid grid-cols-5 gap-2.5 text-center text-xs">
                    {EQ_BANDS.map((band) => {
                      const db = activeChannel.eq[band.key];
                      return (
                        <div key={band.key} className="space-y-1.5">
                          <div className="font-mono text-[11px] text-[#00E5FF] tabular-nums">
                            {db > 0 ? `+${db.toFixed(1)}` : db.toFixed(1)}
                          </div>
                          <input
                            type="range"
                            min={-12}
                            max={12}
                            step={0.5}
                            value={db}
                            onChange={(e) =>
                              updateChannel(activeDspChannel, {
                                eq: { ...activeChannel.eq, [band.key]: Number(e.target.value) },
                              })
                            }
                            className="w-full accent-[#00E5FF]"
                          />
                          <div className="font-mono text-[10px] text-[#94A3B8]">{band.label}</div>
                        </div>
                      );
                    })}
                  </div>
                </div>

                {/* Master Brickwall Limiter Ceiling */}
                <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[#232B3D] pt-3 text-xs">
                  <div className="flex items-center gap-2 text-[#94A3B8]">
                    <AlertTriangle className="h-3.5 w-3.5 text-[#00E5FF]" />
                    <span>Master Brickwall Limiter Ceiling</span>
                  </div>
                  <div className="flex items-center gap-3">
                    <input
                      type="range"
                      min={-60}
                      max={-1}
                      value={Math.round(limiterCeilingDb * 10)}
                      onChange={(e) => onLimiterCeilingChange(Number(e.target.value) / 10)}
                      className="w-36 accent-[#287BFF]"
                    />
                    <span className="w-16 text-right font-mono text-white tabular-nums">
                      {limiterCeilingDb.toFixed(1)} dB
                    </span>
                  </div>
                </div>
              </section>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

const DspToggle: React.FC<{ label: string; active: boolean; onClick: () => void }> = ({
  label,
  active,
  onClick,
}) => (
  <button
    type="button"
    onClick={onClick}
    className={`rounded-lg border px-2.5 py-2 text-left transition-colors cursor-pointer ${
      active
        ? 'border-[#00E5FF]/50 bg-[#00E5FF]/10 text-white'
        : 'border-[#232B3D] bg-[#11151E] text-[#94A3B8]'
    }`}
  >
    <div className="truncate font-medium">{label}</div>
    <div className="mt-0.5 font-mono text-[10px] text-[#00E5FF]">{active ? 'ON' : 'OFF'}</div>
  </button>
);
