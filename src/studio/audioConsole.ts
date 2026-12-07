import {
  AudioBusConfig,
  AudioInputDevice,
  AudioRoutingMode,
  FiveBandEq,
} from './studioEngine';

export type ConsoleChannelId = 'mic' | 'game' | 'external' | 'media';

export type BuiltInAudioPresetId = 'VOICE_CLARITY' | 'GAMING' | 'MUSIC';

export interface ConsoleChannelConfig extends AudioBusConfig {
  channelId: ConsoleChannelId;
  solo: boolean;
  monitoring: boolean;
  limiterEnabled: boolean;
  limiterCeilingDb: number;
  available: boolean;
  unavailableReason: string | null;
}

export interface AudioConsolePreset {
  id: string;
  name: string;
  builtInOrigin: BuiltInAudioPresetId | null;
  channels: Record<ConsoleChannelId, ConsoleChannelConfig>;
  masterVolume: number;
  limiterCeilingDb: number;
  avSyncOffsetMs: number;
}

export interface AudioConsoleProfile {
  id: string;
  name: string;
  routingMode: AudioRoutingMode;
  activePresetLabel: string;
  channels: Record<ConsoleChannelId, ConsoleChannelConfig>;
  masterVolume: number;
  limiterCeilingDb: number;
  avSyncOffsetMs: number;
}

export interface AudioClippingAlert {
  channelId: ConsoleChannelId | 'master';
  channelLabel: string;
  peakDbfs: number;
  message: string;
}

export interface MicFailoverResult {
  activeDeviceId: string | null;
  didFallbackOnDisconnect: boolean;
  didRestorePreferred: boolean;
  notice: string | null;
}

export interface ProcessedPcmBlock {
  samples: Float32Array;
  rmsDbfs: number;
  peakDbfs: number;
  preLimiterPeakDbfs: number;
  isClipping: boolean;
}

export const CLIPPING_THRESHOLD_DBFS = -0.5;

export const BUILT_IN_AUDIO_PRESETS: ReadonlyArray<{
  id: BuiltInAudioPresetId;
  label: string;
  description: string;
}> = [
  {
    id: 'VOICE_CLARITY',
    label: 'Voice Clarity',
    description: 'High-pass rumble cut, 4 kHz vocal presence, tight -40 dBFS gate & 3.5:1 comp.',
  },
  {
    id: 'GAMING',
    label: 'Gaming',
    description: 'Keyboard-rejecting mic gate + balanced 82% gameplay audio with ducking limiter.',
  },
  {
    id: 'MUSIC',
    label: 'Music',
    description: 'Bypasses voice gate & noise suppression for full musical dynamic range.',
  },
];

export function createInitialConsoleChannels(
  existingMic?: AudioBusConfig,
  existingGame?: AudioBusConfig,
): Record<ConsoleChannelId, ConsoleChannelConfig> {
  return {
    mic: {
      id: 'mic',
      channelId: 'mic',
      label: existingMic?.label ?? 'Microphone',
      volume: existingMic?.volume ?? 1.0,
      muted: existingMic?.muted ?? false,
      solo: false,
      monitoring: false,
      noiseSuppression: existingMic?.noiseSuppression ?? true,
      noiseGateEnabled: existingMic?.noiseGateEnabled ?? true,
      noiseGateThresholdDb: existingMic?.noiseGateThresholdDb ?? -42,
      compressorEnabled: existingMic?.compressorEnabled ?? true,
      compressorThresholdDb: existingMic?.compressorThresholdDb ?? -18,
      compressorRatio: existingMic?.compressorRatio ?? 3.0,
      eqEnabled: existingMic?.eqEnabled ?? true,
      eq: existingMic?.eq ?? {
        low80HzDb: -3.0,
        lowMid250HzDb: -1.5,
        mid1kHzDb: 0.5,
        highMid4kHzDb: 2.5,
        high12kHzDb: 1.5,
      },
      limiterEnabled: true,
      limiterCeilingDb: -1.0,
      delayMs: existingMic?.delayMs ?? 0,
      available: true,
      unavailableReason: null,
    },
    game: {
      id: 'game',
      channelId: 'game',
      label: existingGame?.label ?? 'Internal Gameplay Audio',
      volume: existingGame?.volume ?? 0.82,
      muted: existingGame?.muted ?? false,
      solo: false,
      monitoring: false,
      noiseSuppression: false,
      noiseGateEnabled: false,
      noiseGateThresholdDb: -50,
      compressorEnabled: existingGame?.compressorEnabled ?? false,
      compressorThresholdDb: existingGame?.compressorThresholdDb ?? -14,
      compressorRatio: existingGame?.compressorRatio ?? 2.2,
      eqEnabled: existingGame?.eqEnabled ?? false,
      eq: existingGame?.eq ?? {
        low80HzDb: 0,
        lowMid250HzDb: 0,
        mid1kHzDb: 0,
        highMid4kHzDb: 0,
        high12kHzDb: 0,
      },
      limiterEnabled: true,
      limiterCeilingDb: -1.5,
      delayMs: existingGame?.delayMs ?? 0,
      available: false,
      unavailableReason: 'Requires Android 10+ (API 29) AudioPlaybackCapture with MediaProjection.',
    },
    external: {
      id: 'game',
      channelId: 'external',
      label: 'External Audio (USB / Line)',
      volume: 0.9,
      muted: false,
      solo: false,
      monitoring: false,
      noiseSuppression: false,
      noiseGateEnabled: false,
      noiseGateThresholdDb: -48,
      compressorEnabled: true,
      compressorThresholdDb: -16,
      compressorRatio: 2.0,
      eqEnabled: false,
      eq: {
        low80HzDb: 0,
        lowMid250HzDb: 0,
        mid1kHzDb: 0,
        highMid4kHzDb: 0,
        high12kHzDb: 0,
      },
      limiterEnabled: true,
      limiterCeilingDb: -1.5,
      delayMs: 0,
      available: false,
      unavailableReason: 'Connect an external USB audio interface or line-in adapter to activate.',
    },
    media: {
      id: 'game',
      channelId: 'media',
      label: 'Media Playback (BGM / Clips)',
      volume: 0.7,
      muted: false,
      solo: false,
      monitoring: false,
      noiseSuppression: false,
      noiseGateEnabled: false,
      noiseGateThresholdDb: -55,
      compressorEnabled: false,
      compressorThresholdDb: -14,
      compressorRatio: 1.8,
      eqEnabled: false,
      eq: {
        low80HzDb: 0,
        lowMid250HzDb: 0,
        mid1kHzDb: 0,
        highMid4kHzDb: 0,
        high12kHzDb: 0,
      },
      limiterEnabled: true,
      limiterCeilingDb: -2.0,
      delayMs: 0,
      available: true,
      unavailableReason: null,
    },
  };
}

export function applyBuiltInAudioPreset(
  presetId: BuiltInAudioPresetId,
  current: Record<ConsoleChannelId, ConsoleChannelConfig>,
): {
  channels: Record<ConsoleChannelId, ConsoleChannelConfig>;
  masterLimiterCeilingDb: number;
} {
  const next: Record<ConsoleChannelId, ConsoleChannelConfig> = {
    mic: { ...current.mic, eq: { ...current.mic.eq } },
    game: { ...current.game, eq: { ...current.game.eq } },
    external: { ...current.external, eq: { ...current.external.eq } },
    media: { ...current.media, eq: { ...current.media.eq } },
  };

  if (presetId === 'VOICE_CLARITY') {
    next.mic = {
      ...next.mic,
      volume: 1.05,
      noiseSuppression: true,
      noiseGateEnabled: true,
      noiseGateThresholdDb: -40,
      compressorEnabled: true,
      compressorThresholdDb: -18,
      compressorRatio: 3.5,
      eqEnabled: true,
      eq: {
        low80HzDb: -4.0,
        lowMid250HzDb: -2.0,
        mid1kHzDb: 0.5,
        highMid4kHzDb: 3.5,
        high12kHzDb: 2.0,
      },
    };
    next.game.volume = 0.55;
    next.media.volume = 0.45;
    return { channels: next, masterLimiterCeilingDb: -1.0 };
  }

  if (presetId === 'GAMING') {
    next.mic = {
      ...next.mic,
      volume: 1.0,
      noiseSuppression: true,
      noiseGateEnabled: true,
      noiseGateThresholdDb: -42,
      compressorEnabled: true,
      compressorThresholdDb: -16,
      compressorRatio: 3.0,
      eqEnabled: true,
      eq: {
        low80HzDb: -2.5,
        lowMid250HzDb: -1.0,
        mid1kHzDb: 1.0,
        highMid4kHzDb: 2.5,
        high12kHzDb: 1.0,
      },
    };
    next.game = {
      ...next.game,
      volume: 0.82,
      compressorEnabled: true,
      compressorThresholdDb: -14,
      compressorRatio: 2.2,
    };
    next.media.volume = 0.6;
    return { channels: next, masterLimiterCeilingDb: -1.0 };
  }

  // MUSIC preset: bypasses voice gate and noise suppression to preserve musical transients & tails
  next.mic = {
    ...next.mic,
    volume: 0.95,
    noiseSuppression: false,
    noiseGateEnabled: false,
    compressorEnabled: true,
    compressorThresholdDb: -14,
    compressorRatio: 1.8,
    eqEnabled: true,
    eq: {
      low80HzDb: 1.5,
      lowMid250HzDb: 0.5,
      mid1kHzDb: 0.0,
      highMid4kHzDb: 1.0,
      high12kHzDb: 2.5,
    },
  };
  next.external = {
    ...next.external,
    volume: 1.0,
    noiseSuppression: false,
    noiseGateEnabled: false,
    compressorEnabled: true,
    compressorThresholdDb: -12,
    compressorRatio: 1.6,
    eqEnabled: true,
    eq: {
      low80HzDb: 1.0,
      lowMid250HzDb: 0.0,
      mid1kHzDb: 0.0,
      highMid4kHzDb: 0.5,
      high12kHzDb: 1.5,
    },
  };
  next.media.volume = 0.92;
  return { channels: next, masterLimiterCeilingDb: -0.8 };
}

export function createInitialAudioProfiles(): AudioConsoleProfile[] {
  const base = createInitialConsoleChannels();
  const voice = applyBuiltInAudioPreset('VOICE_CLARITY', base);
  const gaming = applyBuiltInAudioPreset('GAMING', base);
  const music = applyBuiltInAudioPreset('MUSIC', base);

  return [
    {
      id: 'prof-streaming',
      name: 'Live Broadcast',
      routingMode: 'AUTOMATIC',
      activePresetLabel: 'Voice Clarity',
      channels: voice.channels,
      masterVolume: 1.0,
      limiterCeilingDb: voice.masterLimiterCeilingDb,
      avSyncOffsetMs: 0,
    },
    {
      id: 'prof-gaming',
      name: 'Gaming Screencast',
      routingMode: 'USB_AUDIO',
      activePresetLabel: 'Gaming',
      channels: gaming.channels,
      masterVolume: 1.0,
      limiterCeilingDb: gaming.masterLimiterCeilingDb,
      avSyncOffsetMs: 0,
    },
    {
      id: 'prof-music',
      name: 'Studio Music',
      routingMode: 'USB_AUDIO',
      activePresetLabel: 'Music',
      channels: music.channels,
      masterVolume: 1.0,
      limiterCeilingDb: music.masterLimiterCeilingDb,
      avSyncOffsetMs: 0,
    },
  ];
}

export function computeSoloMuteMask(
  channels: Record<ConsoleChannelId, ConsoleChannelConfig>,
): Record<ConsoleChannelId, boolean> {
  const list = Object.values(channels);
  const anySolo = list.some((c) => c.solo);
  return {
    mic: !channels.mic.muted && (!anySolo || channels.mic.solo),
    game: !channels.game.muted && (!anySolo || channels.game.solo),
    external: !channels.external.muted && (!anySolo || channels.external.solo),
    media: !channels.media.muted && (!anySolo || channels.media.solo),
  };
}

export function resolveMicrophoneFailover(
  devices: ReadonlyArray<AudioInputDevice>,
  currentSelectedId: string | null,
  preferredDeviceId: string | null,
): MicFailoverResult {
  const eligible = devices.filter(
    (d) => d.available && d.category !== 'INTERNAL_DEVICE_AUDIO',
  );
  const preferred = preferredDeviceId
    ? eligible.find((d) => d.id === preferredDeviceId)
    : undefined;

  if (preferred) {
    const restored = currentSelectedId !== null && currentSelectedId !== preferred.id;
    return {
      activeDeviceId: preferred.id,
      didFallbackOnDisconnect: false,
      didRestorePreferred: restored,
      notice: restored
        ? `Preferred microphone reconnected — restored ${preferred.label}.`
        : null,
    };
  }

  const currentStillPresent = currentSelectedId
    ? eligible.find((d) => d.id === currentSelectedId)
    : undefined;
  if (currentStillPresent) {
    return {
      activeDeviceId: currentStillPresent.id,
      didFallbackOnDisconnect: false,
      didRestorePreferred: false,
      notice: null,
    };
  }

  const fallback = eligible[0] ?? null;
  const didFallback = currentSelectedId !== null && currentSelectedId !== (fallback?.id ?? null);
  return {
    activeDeviceId: fallback?.id ?? null,
    didFallbackOnDisconnect: didFallback,
    didRestorePreferred: false,
    notice: didFallback
      ? `Selected audio input disconnected — safely fell back to ${fallback?.label ?? 'no connected microphone'}.`
      : null,
  };
}

function dbToLinear(db: number): number {
  return Math.pow(10, db / 20);
}

function applyPeakingBiquad(
  samples: Float32Array,
  sampleRateHz: number,
  centerFreqHz: number,
  gainDb: number,
  q = 1.1,
): void {
  if (Math.abs(gainDb) < 0.05) return;
  const a = Math.pow(10, gainDb / 40);
  const omega = (2 * Math.PI * centerFreqHz) / sampleRateHz;
  const alpha = Math.sin(omega) / (2 * q);
  const cosOmega = Math.cos(omega);

  const rawA0 = 1 + alpha / a;
  const b0 = (1 + alpha * a) / rawA0;
  const b1 = (-2 * cosOmega) / rawA0;
  const b2 = (1 - alpha * a) / rawA0;
  const a1 = (-2 * cosOmega) / rawA0;
  const a2 = (1 - alpha / a) / rawA0;

  let z1 = 0;
  let z2 = 0;
  for (let i = 0; i < samples.length; i++) {
    const x = samples[i];
    const y = b0 * x + z1;
    z1 = b1 * x - a1 * y + z2;
    z2 = b2 * x - a2 * y;
    samples[i] = y;
  }
}

/**
 * Pure Float32 PCM DSP processor mirroring Kotlin AudioBusDspProcessor:
 * Gain -> Delay -> Noise Gate -> 5-Band Biquad EQ -> Compressor -> Pre-Limiter Clipping Check -> Brickwall Limiter.
 */
export function processAudioChannelBlock(
  input: Float32Array,
  channel: ConsoleChannelConfig,
  sampleRateHz = 48_000,
): ProcessedPcmBlock {
  if (input.length === 0) {
    return {
      samples: new Float32Array(0),
      rmsDbfs: -96,
      peakDbfs: -96,
      preLimiterPeakDbfs: -96,
      isClipping: false,
    };
  }

  const gain = channel.muted ? 0 : Math.max(0, Math.min(1.5, channel.volume));
  const buf = new Float32Array(input.length);

  // 1. Gain + optional sample delay shift
  let inputStagePeakAbs = 0;
  const delaySamples = Math.max(0, Math.floor((sampleRateHz * Math.min(500, channel.delayMs)) / 1000));
  for (let i = 0; i < input.length; i++) {
    const srcIdx = i - delaySamples;
    const sample = srcIdx >= 0 ? input[srcIdx] * gain : 0;
    buf[i] = sample;
    const a = Math.abs(sample);
    if (a > inputStagePeakAbs) inputStagePeakAbs = a;
  }

  // 2. Noise Gate
  if (channel.noiseGateEnabled) {
    const threshold = dbToLinear(channel.noiseGateThresholdDb);
    let env = 1.0;
    for (let i = 0; i < buf.length; i++) {
      const target = Math.abs(buf[i]) >= threshold ? 1.0 : 0.0;
      env += (target - env) * (target > env ? 0.25 : 0.02);
      buf[i] *= env;
    }
  }

  // 3. 5-Band Biquad Equalizer
  if (channel.eqEnabled) {
    const eq: FiveBandEq = channel.eq;
    applyPeakingBiquad(buf, sampleRateHz, 80, eq.low80HzDb);
    applyPeakingBiquad(buf, sampleRateHz, 250, eq.lowMid250HzDb);
    applyPeakingBiquad(buf, sampleRateHz, 1000, eq.mid1kHzDb);
    applyPeakingBiquad(buf, sampleRateHz, 4000, eq.highMid4kHzDb);
    applyPeakingBiquad(buf, sampleRateHz, 12000, eq.high12kHzDb);
  }

  // 4. Dynamic Range Compressor
  if (channel.compressorEnabled) {
    let env = 0;
    const ratio = Math.max(1, channel.compressorRatio);
    for (let i = 0; i < buf.length; i++) {
      const absVal = Math.abs(buf[i]);
      env += (absVal - env) * (absVal > env ? 0.15 : 0.02);
      const levelDb = env <= 1e-6 ? -96 : 20 * Math.log10(env);
      if (levelDb > channel.compressorThresholdDb) {
        const excess = levelDb - channel.compressorThresholdDb;
        const compressed = channel.compressorThresholdDb + excess / ratio;
        buf[i] *= dbToLinear(compressed - levelDb);
      }
    }
  }

  // Measure both input-stage and pre-limiter peak for automatic clipping warning
  let preLimiterPeakAbs = inputStagePeakAbs;
  for (let i = 0; i < buf.length; i++) {
    const a = Math.abs(buf[i]);
    if (a > preLimiterPeakAbs) preLimiterPeakAbs = a;
  }

  // 5. Brickwall Limiter
  if (channel.limiterEnabled) {
    const ceiling = Math.max(0.05, Math.min(1.0, dbToLinear(channel.limiterCeilingDb)));
    for (let i = 0; i < buf.length; i++) {
      if (buf[i] > ceiling) buf[i] = ceiling;
      else if (buf[i] < -ceiling) buf[i] = -ceiling;
    }
  }

  let sumSq = 0;
  let peakAbs = 0;
  for (let i = 0; i < buf.length; i++) {
    const s = Math.max(-1, Math.min(1, buf[i]));
    buf[i] = s;
    const a = Math.abs(s);
    if (a > peakAbs) peakAbs = a;
    sumSq += s * s;
  }

  const rms = Math.sqrt(sumSq / buf.length);
  const rmsDbfs = rms <= 1e-6 ? -96 : Math.max(-96, Math.min(0, 20 * Math.log10(rms)));
  const peakDbfs = peakAbs <= 1e-6 ? -96 : Math.max(-96, Math.min(0, 20 * Math.log10(peakAbs)));
  const preLimiterPeakDbfs =
    preLimiterPeakAbs <= 1e-6 ? -96 : 20 * Math.log10(preLimiterPeakAbs);
  const isClipping =
    preLimiterPeakAbs >= dbToLinear(CLIPPING_THRESHOLD_DBFS) ||
    peakDbfs >= CLIPPING_THRESHOLD_DBFS;

  return {
    samples: buf,
    rmsDbfs,
    peakDbfs,
    preLimiterPeakDbfs,
    isClipping,
  };
}

export function mixFourChannels(
  inputs: Partial<Record<ConsoleChannelId, Float32Array>>,
  channels: Record<ConsoleChannelId, ConsoleChannelConfig>,
  masterVolume: number,
  masterLimiterCeilingDb: number,
  sampleRateHz = 48_000,
): {
  channelBlocks: Record<ConsoleChannelId, ProcessedPcmBlock>;
  masterBlock: ProcessedPcmBlock;
  clippingAlert: AudioClippingAlert | null;
} {
  const mask = computeSoloMuteMask(channels);
  const length = Math.max(
    0,
    ...(['mic', 'game', 'external', 'media'] as const).map((id) => inputs[id]?.length ?? 0),
  );
  const empty = new Float32Array(length);

  const channelBlocks = {
    mic: mask.mic && inputs.mic
      ? processAudioChannelBlock(inputs.mic, channels.mic, sampleRateHz)
      : processAudioChannelBlock(empty, { ...channels.mic, muted: true }, sampleRateHz),
    game: mask.game && inputs.game
      ? processAudioChannelBlock(inputs.game, channels.game, sampleRateHz)
      : processAudioChannelBlock(empty, { ...channels.game, muted: true }, sampleRateHz),
    external: mask.external && inputs.external
      ? processAudioChannelBlock(inputs.external, channels.external, sampleRateHz)
      : processAudioChannelBlock(empty, { ...channels.external, muted: true }, sampleRateHz),
    media: mask.media && inputs.media
      ? processAudioChannelBlock(inputs.media, channels.media, sampleRateHz)
      : processAudioChannelBlock(empty, { ...channels.media, muted: true }, sampleRateHz),
  };

  const summed = new Float32Array(length);
  for (let i = 0; i < length; i++) {
    summed[i] =
      channelBlocks.mic.samples[i] +
      channelBlocks.game.samples[i] +
      channelBlocks.external.samples[i] +
      channelBlocks.media.samples[i];
  }

  const masterCfg: ConsoleChannelConfig = {
    ...channels.mic,
    channelId: 'mic',
    label: 'Master Program Bus',
    volume: masterVolume,
    muted: false,
    noiseSuppression: false,
    noiseGateEnabled: false,
    compressorEnabled: false,
    eqEnabled: false,
    delayMs: 0,
    limiterEnabled: true,
    limiterCeilingDb: masterLimiterCeilingDb,
  };
  const masterBlock = processAudioChannelBlock(summed, masterCfg, sampleRateHz);

  let clippingAlert: AudioClippingAlert | null = null;
  if (masterBlock.isClipping) {
    clippingAlert = {
      channelId: 'master',
      channelLabel: 'Master Output',
      peakDbfs: masterBlock.preLimiterPeakDbfs,
      message: `Master Output clipping (${masterBlock.preLimiterPeakDbfs.toFixed(1)} dBFS pre-limiter). Auto-trim or lower faders.`,
    };
  } else {
    for (const id of ['mic', 'game', 'external', 'media'] as const) {
      if (channelBlocks[id].isClipping) {
        clippingAlert = {
          channelId: id,
          channelLabel: channels[id].label,
          peakDbfs: channelBlocks[id].preLimiterPeakDbfs,
          message: `${channels[id].label} clipping (${channelBlocks[id].preLimiterPeakDbfs.toFixed(1)} dBFS). Lower input gain or tap Auto-Trim.`,
        };
        break;
      }
    }
  }

  return { channelBlocks, masterBlock, clippingAlert };
}

export function autoTrimVolume(currentVolume: number): number {
  return Math.max(0.25, Number((currentVolume - 0.15).toFixed(2)));
}
