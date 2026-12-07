import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Camera,
  CheckCircle2,
  Cpu,
  HardDrive,
  Info,
  Mic,
  Monitor,
  ShieldAlert,
  Smartphone,
  Thermometer,
  Video,
  Zap,
} from 'lucide-react';
import {
  ClampedCompatibilityResult,
  CompatibilityProfileTier,
  PHYSICAL_COMPATIBILITY_TEST_MATRIX,
  REFERENCE_COMPATIBILITY_DEVICES,
  ResolutionPresetId,
  clampRequestedCompatibilitySettings,
  evaluateUniversalCompatibility,
} from '../../studio/universalCompatibility';

interface UniversalCompatibilityViewProps {
  resolutionPreset: ResolutionPresetId;
  fps: 30 | 60;
  bitrateKbps: number;
  maxHardwareEncoders: number;
  onApplyCompatibilityProfile: (params: {
    resolutionPreset: ResolutionPresetId;
    fps: 30 | 60;
    bitrateKbps: number;
    maxHardwareEncoders: number;
    encoder: 'H264_AVC' | 'H265_HEVC';
  }) => void;
}

const THREE_PROFILES: ReadonlyArray<{
  tier: CompatibilityProfileTier;
  subtitle: string;
  typicalOutput: string;
  outputsRule: string;
}> = [
  {
    tier: 'PERFORMANCE',
    subtitle: 'For devices with limited RAM, 1 HW encoder, legacy camera, or warm thermals.',
    typicalOutput: '540p–720p · 30 FPS · 1800–2800 kbps',
    outputsRule: '1 hardware output · single orientation',
  },
  {
    tier: 'BALANCED',
    subtitle: 'Recommended default for most Android phones with steady thermals.',
    typicalOutput: '1080p · 30 FPS · 4500 kbps (or max supported)',
    outputsRule: 'Up to 2 hardware outputs · dual 16:9+9:16 if 2+ encoders',
  },
  {
    tier: 'HIGH QUALITY',
    subtitle: 'For capable 64-bit 8–12 GB phones with 3+ HW encoders and 60 FPS camera.',
    typicalOutput: '1080p · 60 FPS · 6000 kbps · H.264 / HEVC',
    outputsRule: 'Up to 4 hardware outputs · dual 16:9+9:16 enabled',
  },
];

export const UniversalCompatibilityView: React.FC<UniversalCompatibilityViewProps> = ({
  resolutionPreset,
  fps,
  bitrateKbps,
  maxHardwareEncoders,
  onApplyCompatibilityProfile,
}) => {
  const [selectedDeviceId, setSelectedDeviceId] = useState<string>(
    REFERENCE_COMPATIBILITY_DEVICES[1].id,
  );
  const [clampResult, setClampResult] = useState<ClampedCompatibilityResult | null>(null);
  const [appliedNotice, setAppliedNotice] = useState<string | null>(null);

  const selectedDevice = useMemo(
    () =>
      REFERENCE_COMPATIBILITY_DEVICES.find((d) => d.id === selectedDeviceId) ??
      REFERENCE_COMPATIBILITY_DEVICES[1],
    [selectedDeviceId],
  );

  const recommendation = useMemo(
    () => evaluateUniversalCompatibility(selectedDevice),
    [selectedDevice],
  );

  const handleSelectDevice = (id: string) => {
    setSelectedDeviceId(id);
    setClampResult(null);
    setAppliedNotice(null);
  };

  const handleApplyRecommended = () => {
    onApplyCompatibilityProfile({
      resolutionPreset: recommendation.resolutionPreset,
      fps: recommendation.fps,
      bitrateKbps: recommendation.bitrateKbps,
      maxHardwareEncoders: recommendation.hardwareEncoderInstances,
      encoder: recommendation.encoder,
    });
    setAppliedNotice(
      `Applied ${recommendation.recommendedProfile} profile: ${recommendation.resolutionPreset} · ${recommendation.fps} FPS · ${recommendation.bitrateKbps} kbps · max ${recommendation.maxPracticalOutputs} output(s).`,
    );
  };

  const handleTestUnsupportedClamp = () => {
    const result = clampRequestedCompatibilitySettings(selectedDevice, {
      resolutionPreset: '1080p',
      fps: 60,
      bitrateKbps: 8500,
      preferHevc: true,
      requestedSimultaneousOutputs: 3,
      requireDualOrientation: true,
    });
    setClampResult(result);
  };

  const audioSummary = [
    selectedDevice.audio.hasBuiltInMic ? 'Built-in Mic' : null,
    selectedDevice.audio.hasUsbAudioInput ? 'USB Audio' : null,
    selectedDevice.audio.hasWiredHeadset ? 'Wired Headset' : null,
    selectedDevice.audio.hasBluetoothAudioInput ? 'Bluetooth SCO' : null,
    selectedDevice.audio.supportsInternalPlaybackCapture ? 'Internal Capture OK' : 'No Internal Capture',
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <div className="space-y-6" data-testid="universal-compatibility-view">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h1 className="text-lg font-semibold text-white">
            Universal Android Hardware Compatibility
          </h1>
          <p className="text-xs text-[#94A3B8]">
            Detects Android version, RAM, CPU, GPU, hardware video encoders, Camera2 level, audio
            devices, storage, and thermal status — automatically recommending safe settings without
            ever forcing unsupported resolutions or encoder counts.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2 shrink-0">
          <button
            type="button"
            data-testid="apply-compat-profile-btn"
            onClick={handleApplyRecommended}
            className="inline-flex min-h-[38px] items-center gap-2 rounded-lg bg-[#287BFF] px-4 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
          >
            <Zap className="h-3.5 w-3.5" />
            <span>Apply {recommendation.recommendedProfile}</span>
          </button>
          <button
            type="button"
            data-testid="test-clamp-guard-btn"
            onClick={handleTestUnsupportedClamp}
            className="inline-flex min-h-[38px] items-center gap-2 rounded-lg border border-[#00E5FF]/45 bg-[#00E5FF]/10 px-3.5 py-2 text-xs font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
          >
            <ShieldAlert className="h-3.5 w-3.5" />
            <span>Test 1080p60 / 3-Output Guard</span>
          </button>
        </div>
      </div>

      {/* Device Archetype Selector */}
      <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-xs font-semibold text-white">
            <Smartphone className="h-4 w-4 text-[#00E5FF]" />
            <span>Inspect Android Hardware Profile</span>
          </div>
          <span className="font-mono text-[11px] text-[#94A3B8]">
            Active Studio: {resolutionPreset} · {fps} FPS · {bitrateKbps} kbps ({maxHardwareEncoders} HW enc)
          </span>
        </div>

        <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-4">
          {REFERENCE_COMPATIBILITY_DEVICES.map((dev) => {
            const selected = dev.id === selectedDevice.id;
            return (
              <button
                key={dev.id}
                type="button"
                data-testid={`compat-device-${dev.id}`}
                onClick={() => handleSelectDevice(dev.id)}
                className={`rounded-lg border p-3 text-left text-xs cursor-pointer ${
                  selected
                    ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-white'
                    : 'border-[#232B3D] bg-[#11151E] text-[#94A3B8] hover:text-white'
                }`}
              >
                <div className="font-semibold text-white">{dev.deviceLabel}</div>
                <div className="mt-0.5 text-[11px] text-[#94A3B8]">{dev.categoryLabel}</div>
              </button>
            );
          })}
        </div>
      </section>

      {appliedNotice && (
        <div
          data-testid="compat-applied-notice"
          role="status"
          className="flex items-center gap-2 rounded-xl border border-[#00E5FF]/40 bg-[#00E5FF]/10 px-4 py-3 text-xs text-[#E2E8F0]"
        >
          <CheckCircle2 className="h-4 w-4 shrink-0 text-[#00E5FF]" />
          <span>{appliedNotice}</span>
        </div>
      )}

      {/* Three Automatic Profiles Comparison (PERFORMANCE | BALANCED | HIGH QUALITY) */}
      <section className="grid grid-cols-1 gap-3 md:grid-cols-3">
        {THREE_PROFILES.map((card) => {
          const isRecommended = recommendation.recommendedProfile === card.tier;
          return (
            <div
              key={card.tier}
              data-testid={`compat-tier-card-${card.tier.replace(/\s+/g, '-')}`}
              className={`rounded-xl border p-4 space-y-2 ${
                isRecommended
                  ? 'border-[#00E5FF] bg-[#181D28]'
                  : 'border-[#262F42] bg-[#141923] opacity-80'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-white">{card.tier}</span>
                <span
                  className={`font-mono text-[10px] font-semibold ${
                    isRecommended ? 'text-[#00E5FF]' : 'text-[#64748B]'
                  }`}
                >
                  {isRecommended ? 'AUTO RECOMMENDED' : 'STANDBY'}
                </span>
              </div>
              <p className="text-xs text-[#94A3B8]">{card.subtitle}</p>
              <div className="border-t border-[#232B3D] pt-2 text-[11px] font-mono text-[#CBD5E1]">
                <div>{card.typicalOutput}</div>
                <div className="mt-0.5 text-[#64748B]">{card.outputsRule}</div>
              </div>
            </div>
          );
        })}
      </section>

      {/* Auto Recommendation Summary + Clamp Guard Output */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
        <section className="xl:col-span-6 rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
          <div className="flex items-center justify-between border-b border-[#262F42] pb-3">
            <h2 className="text-sm font-semibold text-white">
              Automatic Recommendation for Selected Device
            </h2>
            <span
              data-testid="recommended-profile-label"
              className="font-mono text-xs font-semibold text-[#00E5FF]"
            >
              {recommendation.recommendedProfile}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2.5 text-xs">
            <RecField
              label="Video Resolution"
              value={`${recommendation.resolutionPreset} (Max: ${recommendation.supportedResolutions[recommendation.supportedResolutions.length - 1]})`}
            />
            <RecField label="Frame Rate" value={`${recommendation.fps} FPS`} />
            <RecField label="Video Bitrate" value={`${recommendation.bitrateKbps} kbps`} />
            <RecField
              label="Hardware Encoder"
              value={`${recommendation.encoder} · ${recommendation.encoderLabel}`}
            />
            <RecField
              label="Max Practical Outputs"
              value={`${recommendation.maxPracticalOutputs} (${recommendation.hardwareEncoderInstances} HW codec instance${recommendation.hardwareEncoderInstances === 1 ? '' : 's'})`}
            />
            <RecField
              label="Dual 16:9 + 9:16"
              value={recommendation.supportsDualOrientation ? 'Supported' : 'Disabled for Safety'}
            />
          </div>

          <p className="text-xs leading-relaxed text-[#94A3B8]">{recommendation.summaryReason}</p>

          {clampResult && (
            <div
              data-testid="compat-clamp-result"
              role="alert"
              className={`rounded-xl border p-3.5 text-xs space-y-2 ${
                clampResult.wasClamped
                  ? 'border-[#F59E0B]/55 bg-[#F59E0B]/10'
                  : 'border-[#00E5FF]/45 bg-[#00E5FF]/10'
              }`}
            >
              <div className="font-semibold text-white">
                {clampResult.wasClamped
                  ? 'Unsupported Request Safely Clamped to Device Hardware Limits'
                  : 'Requested 1080p60 / 3-Output Profile Supported on This Device'}
              </div>
              <div className="font-mono text-[11px] text-[#CBD5E1] tabular-nums">
                Allowed: {clampResult.resolutionPreset} · {clampResult.fps} FPS ·{' '}
                {clampResult.bitrateKbps} kbps · {clampResult.encoder} · max{' '}
                {clampResult.allowedOutputs} output(s) · dual:{' '}
                {clampResult.dualOrientationAllowed ? 'Yes' : 'No'}
              </div>
              {clampResult.warnings.length > 0 && (
                <ul className="space-y-1 text-[11px] text-[#E2E8F0]">
                  {clampResult.warnings.map((w) => (
                    <li key={w.code}>• {w.title}: {w.message}</li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </section>

        {/* Clear Compatibility Warnings */}
        <section className="xl:col-span-6 rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-3">
          <div className="flex items-center justify-between border-b border-[#262F42] pb-3">
            <h2 className="text-sm font-semibold text-white">
              Clear Compatibility Warnings ({recommendation.warnings.length})
            </h2>
            <span className="font-mono text-xs text-[#94A3B8]">
              {recommendation.warnings.length === 0 ? 'ALL CLEAR' : 'ACTIONABLE GUARD'}
            </span>
          </div>

          {recommendation.warnings.length === 0 ? (
            <div className="flex items-start gap-2.5 rounded-lg border border-[#00E5FF]/35 bg-[#11151E] p-3.5 text-xs text-[#CBD5E1]">
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-[#00E5FF]" />
              <div>
                <div className="font-semibold text-white">No compatibility limitations detected</div>
                <p className="mt-0.5 text-[#94A3B8]">
                  This device supports 1080p60 hardware encoding, OpenGL ES 3+, internal audio
                  capture, ample recording storage, and nominal thermals.
                </p>
              </div>
            </div>
          ) : (
            <div className="space-y-2.5" data-testid="compat-warnings-list">
              {recommendation.warnings.map((w) => (
                <div
                  key={w.code}
                  className={`flex items-start gap-2.5 rounded-lg border p-3 text-xs ${
                    w.severity === 'BLOCKING'
                      ? 'border-[#F43F5E]/55 bg-[#F43F5E]/10'
                      : w.severity === 'WARNING'
                        ? 'border-[#F59E0B]/45 bg-[#F59E0B]/10'
                        : 'border-[#232B3D] bg-[#11151E]'
                  }`}
                >
                  {w.severity === 'BLOCKING' ? (
                    <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0 text-[#F43F5E]" />
                  ) : w.severity === 'WARNING' ? (
                    <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#F59E0B]" />
                  ) : (
                    <Info className="mt-0.5 h-4 w-4 shrink-0 text-[#00E5FF]" />
                  )}
                  <div className="min-w-0">
                    <div className="font-semibold text-white">{w.title}</div>
                    <p className="mt-0.5 text-[11px] leading-relaxed text-[#CBD5E1]">{w.message}</p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>

      {/* 9 Detected Hardware & System Probes */}
      <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
        <div className="flex items-center justify-between border-b border-[#262F42] pb-3">
          <h2 className="text-sm font-semibold text-white">
            9 Detected Android Hardware &amp; System Signals
          </h2>
          <span className="font-mono text-xs text-[#00E5FF]">9 / 9 Probed</span>
        </div>

        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3 text-xs">
          <ProbeCard
            icon={<Smartphone className="h-4 w-4 text-[#00E5FF]" />}
            label="1. Android Version"
            value={`Android ${selectedDevice.androidVersionLabel} (API ${selectedDevice.androidApiLevel})`}
            detail={
              selectedDevice.androidApiLevel >= 29
                ? 'Supports AudioPlaybackCapture & Thermal API'
                : 'Pre-Android 10: internal audio capture disabled'
            }
          />
          <ProbeCard
            icon={<HardDrive className="h-4 w-4 text-[#8B5CF6]" />}
            label="2. RAM"
            value={`${(selectedDevice.totalRamMb / 1024).toFixed(0)} GB Total · ${selectedDevice.availableRamMb} MB Free`}
            detail={selectedDevice.isLowRamDevice ? 'ActivityManager.isLowRamDevice = true' : 'Standard memory tier'}
          />
          <ProbeCard
            icon={<Cpu className="h-4 w-4 text-[#00E5FF]" />}
            label="3. CPU"
            value={`${selectedDevice.cpuCores} Cores · ${selectedDevice.is64BitCpu ? '64-bit' : '32-bit'}`}
            detail={selectedDevice.cpuSocModel}
          />
          <ProbeCard
            icon={<Monitor className="h-4 w-4 text-[#287BFF]" />}
            label="4. GPU"
            value={selectedDevice.gpuRenderer}
            detail={`OpenGL ES ${selectedDevice.glEsMajorVersion}.0+ hardware rendering`}
          />
          <ProbeCard
            icon={<Video className="h-4 w-4 text-[#00E5FF]" />}
            label="5. Hardware Video Encoder"
            value={`${recommendation.hardwareEncoderInstances} HW Instance(s) · ${recommendation.encoder}`}
            detail={selectedDevice.videoEncoders.map((e) => e.codecName).join(', ')}
          />
          <ProbeCard
            icon={<Camera className="h-4 w-4 text-[#8B5CF6]" />}
            label="6. Camera Capabilities"
            value={`Camera2 ${selectedDevice.camera.hardwareLevel} · ${selectedDevice.camera.maxVideoWidth}x${selectedDevice.camera.maxVideoHeight}`}
            detail={selectedDevice.camera.supports60FpsVideo ? '60 FPS video range reported' : '30 FPS max video range'}
          />
          <ProbeCard
            icon={<Mic className="h-4 w-4 text-[#00E5FF]" />}
            label="7. Audio Devices"
            value={selectedDevice.audio.hasUsbAudioInput ? 'USB + Built-in Mic' : 'Built-in / Headset'}
            detail={audioSummary}
          />
          <ProbeCard
            icon={<HardDrive className="h-4 w-4 text-[#287BFF]" />}
            label="8. Available Storage"
            value={
              selectedDevice.availableStorageMb >= 1024
                ? `${(selectedDevice.availableStorageMb / 1024).toFixed(1)} GB Free`
                : `${selectedDevice.availableStorageMb} MB Free`
            }
            detail={
              selectedDevice.availableStorageMb < 500
                ? 'Critically low: disable local MP4 recording'
                : 'Ready for local MP4 recording'
            }
          />
          <ProbeCard
            icon={<Thermometer className="h-4 w-4 text-[#F59E0B]" />}
            label="9. Thermal Status"
            value={selectedDevice.thermalState}
            detail={
              selectedDevice.thermalState === 'NOMINAL'
                ? 'Normal thermal headroom'
                : 'Profile throttled to protect device'
            }
          />
        </div>
      </section>

      {/* Physical Android Device Testing Matrix (Honest Pending Status) */}
      <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-start sm:justify-between border-b border-[#262F42] pb-3">
          <div className="min-w-0 flex-1">
            <h2 className="text-sm font-semibold text-white">
              Physical Android Device Compatibility Verification Matrix
            </h2>
            <p className="text-xs text-[#94A3B8]">
              Run <span className="font-mono text-[#CBD5E1]">scripts/collect_device_compatibility.sh</span>{' '}
              and <span className="font-mono text-[#CBD5E1]">UniversalCompatibilityDeviceProbeTest</span>{' '}
              on physical entry, mid-range, and flagship Android phones. No hardware results are
              fabricated.
            </p>
          </div>
          <span className="shrink-0 font-mono text-xs text-[#F59E0B]">PENDING DEVICE RUN</span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-[#232B3D] text-[#94A3B8]">
              <tr>
                <th className="py-2 pr-4 font-medium">Profile Tier</th>
                <th className="py-2 pr-4 font-medium">Target Physical Handset Class</th>
                <th className="py-2 pr-4 font-medium">Android Versions</th>
                <th className="py-2 pr-4 font-medium">Status</th>
                <th className="py-2 font-medium">ADB Probe Command</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#232B3D]">
              {PHYSICAL_COMPATIBILITY_TEST_MATRIX.map((slot) => (
                <tr key={slot.tier}>
                  <td className="py-3 pr-4 font-mono font-semibold text-white">{slot.tier}</td>
                  <td className="py-3 pr-4 text-[#CBD5E1]">{slot.targetHandsetClass}</td>
                  <td className="py-3 pr-4 font-mono text-[11px] text-[#94A3B8]">
                    {slot.androidVersions}
                  </td>
                  <td className="py-3 pr-4 font-mono text-[11px] text-[#F59E0B]">
                    Pending physical device execution
                  </td>
                  <td className="py-3 font-mono text-[11px] text-[#00E5FF]">
                    {slot.adbProbeCommand}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
};

const RecField: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
    <div className="text-[11px] text-[#94A3B8]">{label}</div>
    <div className="mt-1 font-mono text-xs font-semibold text-white break-words">{value}</div>
  </div>
);

const ProbeCard: React.FC<{
  icon: React.ReactNode;
  label: string;
  value: string;
  detail: string;
}> = ({ icon, label, value, detail }) => (
  <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3 space-y-1">
    <div className="flex items-center gap-2 text-[#94A3B8]">
      {icon}
      <span>{label}</span>
    </div>
    <div className="font-mono text-xs font-semibold text-white">{value}</div>
    <div className="text-[11px] text-[#64748B]">{detail}</div>
  </div>
);
